package com.turfmanagement.booking;

import com.turfmanagement.IntegrationTest;
import com.turfmanagement.common.ConflictException;
import com.turfmanagement.config.AppProperties;
import com.turfmanagement.lock.RedisLockService;
import com.turfmanagement.turf.TurfService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class BookingConcurrencyIT extends IntegrationTest {

    static final LocalDate DAY = LocalDate.of(2030, 7, 3);
    static final int THREADS = 24;

    @Autowired BookingService bookingService;
    @Autowired BookingRepository bookings;
    @Autowired TurfService turfService;
    @Autowired TransactionTemplate tx;
    @Autowired ApplicationEventPublisher events;
    @Autowired AppProperties props;
    @Autowired Clock clock;
    @Autowired RedisLockService realLocks;

    @Test
    void manyClientsRacingForTheSameSlot_exactlyOneWins() throws Exception {
        Outcome outcome = race(bookingService, i -> request(18, 2, i));

        assertThat(outcome.successes).isEqualTo(1);
        assertThat(outcome.conflicts).isEqualTo(THREADS - 1);
        // With the lock, requests are serialised: every loser is turned away by the cheap
        // overlap check and none has to be rolled back by the constraint.
        assertThat(outcome.caughtByConstraint).isZero();
        assertThat(outcome.other).isEmpty();
        assertThat(confirmedRows()).isEqualTo(1);
    }

    @Test
    void overlappingButDifferentRanges_neverProduceOverlappingConfirmedBookings() throws Exception {
        // Starts spread over 16:00..21:00 with 2-3 hour durations: many pairs overlap.
        race(bookingService, i -> request(16 + (i % 6), 2 + (i % 2), i));

        Integer overlaps = jdbc.queryForObject("""
                select count(*) from booking a join booking b
                  on a.turf_id = b.turf_id and a.id < b.id
                 and a.status = 'CONFIRMED' and b.status = 'CONFIRMED'
                 and a.start_time < b.end_time and a.end_time > b.start_time
                """, Integer.class);
        assertThat(overlaps).isZero();
        assertThat(confirmedRows()).isPositive();
    }

    @Test
    void withoutTheLockOrTheOverlapCheck_theDatabaseConstraintAloneStopsDoubleBooking() throws Exception {
        RedisLockService noLock = new RedisLockService(redis, props) {
            @Override
            public <T> T withLock(String key, Supplier<T> action) {
                return action.get(); // simulates Redis down / lock lease expired
            }
        };
        // Worst-case race: every request's application-level overlap check sees "free".
        BookingRepository blindRepo = (BookingRepository) Proxy.newProxyInstance(
                BookingRepository.class.getClassLoader(), new Class<?>[]{BookingRepository.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("existsOverlapping")) {
                        return false;
                    }
                    try {
                        return method.invoke(bookings, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        BookingService unprotected = new BookingService(blindRepo, turfService, noLock, tx, events, props, clock);

        Outcome outcome = race(unprotected, i -> request(18, 2, i));

        assertThat(outcome.successes).isEqualTo(1);
        assertThat(outcome.conflicts).isEqualTo(THREADS - 1);
        assertThat(outcome.caughtByConstraint).isEqualTo(THREADS - 1); // every loser stopped by PostgreSQL
        assertThat(outcome.other).isEmpty();
        assertThat(confirmedRows()).isEqualTo(1);
    }

    private static CreateBookingRequest request(int startHour, int hours, int client) {
        return new CreateBookingRequest(1L, "Client " + client, "client" + client + "@example.com",
                "+1 555 000 " + String.format("%04d", client), DAY, startHour, hours);
    }

    private Integer confirmedRows() {
        return jdbc.queryForObject("select count(*) from booking where status = 'CONFIRMED'", Integer.class);
    }

    private record Outcome(int successes, int conflicts, int caughtByConstraint, List<Throwable> other) {
    }

    private static Outcome race(BookingService service, java.util.function.IntFunction<CreateBookingRequest> requests)
            throws Exception {
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<BookingResponse>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                int client = i;
                Callable<BookingResponse> attempt = () -> {
                    ready.countDown();
                    go.await();
                    return service.create(requests.apply(client));
                };
                futures.add(pool.submit(attempt));
            }
            ready.await();
            go.countDown(); // release every thread at once

            int ok = 0, conflicts = 0, byConstraint = 0;
            List<Throwable> other = new ArrayList<>();
            for (Future<BookingResponse> f : futures) {
                try {
                    f.get();
                    ok++;
                } catch (java.util.concurrent.ExecutionException e) {
                    if (e.getCause() instanceof ConflictException c) {
                        conflicts++;
                        if (c.getCause() instanceof org.springframework.dao.DataIntegrityViolationException) {
                            byConstraint++;
                        }
                    } else {
                        other.add(e.getCause());
                    }
                }
            }
            return new Outcome(ok, conflicts, byConstraint, other);
        }
    }
}
