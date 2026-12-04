package com.turfmanagement.lock;

import com.turfmanagement.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Single-instance Redis lock (SET key token NX PX ttl + compare-and-delete release).
 *
 * <ul>
 *   <li>NX makes acquisition atomic: only one client can create the key.</li>
 *   <li>PX (ttl) means a crashed holder cannot block the slot forever.</li>
 *   <li>The random token plus a Lua compare-and-delete means a client whose lock already
 *       expired can never delete a lock that someone else now holds.</li>
 * </ul>
 *
 * A lease can still expire while its holder is paused (GC, slow DB), so the lock is not the
 * correctness guarantee: the database exclusion constraint is. The lock serialises contenders
 * so they get a fast, clean answer instead of racing to the constraint.
 */
@Service
public class RedisLockService {

    private static final Logger log = LoggerFactory.getLogger(RedisLockService.class);

    private static final RedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final Duration wait;

    public RedisLockService(StringRedisTemplate redis, AppProperties props) {
        this.redis = redis;
        this.ttl = props.lock().ttl();
        this.wait = props.lock().maxWait();
    }

    /**
     * Runs {@code action} while holding the lock {@code key}. Waits up to the configured time
     * for a busy lock, then throws {@link LockUnavailableException}. If Redis itself is
     * unreachable the action runs unlocked (fail-open) and the database constraint still
     * prevents double booking.
     */
    public <T> T withLock(String key, Supplier<T> action) {
        String token = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = acquire(key, token);
        } catch (DataAccessException e) {
            log.warn("Redis unavailable, running '{}' without a distributed lock: {}", key, e.getMessage());
            return action.get();
        }
        if (!locked) {
            throw new LockUnavailableException("Another booking for this turf and day is in progress. Please retry.");
        }
        try {
            return action.get();
        } finally {
            release(key, token);
        }
    }

    boolean acquire(String key, String token) {
        long deadline = System.nanoTime() + wait.toNanos();
        while (true) {
            if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, ttl))) {
                return true;
            }
            if (System.nanoTime() >= deadline) {
                return false;
            }
            sleepWithJitter();
        }
    }

    boolean release(String key, String token) {
        try {
            Long deleted = redis.execute(RELEASE, List.of(key), token);
            return deleted != null && deleted == 1L;
        } catch (DataAccessException e) {
            log.warn("Could not release lock '{}' (it will expire on its own): {}", key, e.getMessage());
            return false;
        }
    }

    private static void sleepWithJitter() {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(10, 40));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LockUnavailableException("Interrupted while waiting for lock");
        }
    }
}
