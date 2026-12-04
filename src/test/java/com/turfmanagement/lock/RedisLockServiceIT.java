package com.turfmanagement.lock;

import com.turfmanagement.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedisLockServiceIT extends IntegrationTest {

    @Autowired RedisLockService locks;

    @Test
    void onlyOneHolderAtATime() {
        assertThat(locks.acquire("lock:t1", "a")).isTrue();
        long start = System.nanoTime();
        assertThat(locks.acquire("lock:t1", "b")).isFalse(); // waits max-wait, then gives up
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofSeconds(2));
    }

    @Test
    void onlyTheOwnerCanRelease() {
        locks.acquire("lock:t2", "owner");
        assertThat(locks.release("lock:t2", "intruder")).isFalse();
        assertThat(redis.opsForValue().get("lock:t2")).isEqualTo("owner");
        assertThat(locks.release("lock:t2", "owner")).isTrue();
        assertThat(redis.hasKey("lock:t2")).isFalse();
    }

    @Test
    void lockHasATtlSoACrashedHolderCannotBlockForever() {
        locks.acquire("lock:t3", "crashed");
        Long ttlMs = redis.getExpire("lock:t3", TimeUnit.MILLISECONDS);
        assertThat(ttlMs).isPositive().isLessThanOrEqualTo(10_000);
    }

    @Test
    void withLock_releasesEvenWhenTheActionThrows() {
        assertThatThrownBy(() -> locks.withLock("lock:t4", () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(redis.hasKey("lock:t4")).isFalse();
    }

    @Test
    void withLock_waitsForABusyLockThenProceeds() throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> locks.withLock("lock:t5", () -> {
            held.countDown();
            sleep(300);
            return "first";
        }));
        held.await();
        String second = locks.withLock("lock:t5", () -> "second");
        assertThat(first.get()).isEqualTo("first");
        assertThat(second).isEqualTo("second");
    }

    @Test
    void withLock_givesUpWithLockUnavailableWhenHeldTooLong() {
        locks.acquire("lock:t6", "someone-else");
        assertThatThrownBy(() -> locks.withLock("lock:t6", () -> "never"))
                .isInstanceOf(LockUnavailableException.class);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
