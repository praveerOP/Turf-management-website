package com.turfmanagement.booking;

import com.turfmanagement.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The exclusion constraint on its own, bypassing all application code. */
class BookingConstraintIT extends IntegrationTest {

    @Test
    void overlappingConfirmedBookingsAreRejected() {
        insert(1, "2030-07-03 18:00", "2030-07-03 20:00", "CONFIRMED");
        assertThatThrownBy(() -> insert(1, "2030-07-03 19:00", "2030-07-03 21:00", "CONFIRMED"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("booking_no_overlap");
    }

    @Test
    void backToBackBookingsAreAllowed_becauseRangesAreHalfOpen() {
        insert(1, "2030-07-03 18:00", "2030-07-03 20:00", "CONFIRMED");
        assertThatCode(() -> insert(1, "2030-07-03 20:00", "2030-07-03 22:00", "CONFIRMED")).doesNotThrowAnyException();
    }

    @Test
    void cancelledBookingsDoNotBlockTheSlot() {
        insert(1, "2030-07-03 18:00", "2030-07-03 20:00", "CANCELLED");
        assertThatCode(() -> insert(1, "2030-07-03 18:00", "2030-07-03 20:00", "CONFIRMED")).doesNotThrowAnyException();
    }

    @Test
    void sameTimeOnADifferentTurfIsAllowed() {
        insert(1, "2030-07-03 18:00", "2030-07-03 20:00", "CONFIRMED");
        assertThatCode(() -> insert(2, "2030-07-03 18:00", "2030-07-03 20:00", "CONFIRMED")).doesNotThrowAnyException();
    }

    private void insert(long turfId, String start, String end, String status) {
        jdbc.update("""
                insert into booking (id, turf_id, customer_name, customer_email, customer_phone, start_time, end_time,
                                     hours, price_per_hour, total_amount, status, created_at)
                values (?, ?, 'x', 'x@example.com', '5551234567', ?::timestamp, ?::timestamp, 2, 50, 100, ?, now())
                """, UUID.randomUUID(), turfId, start, end, status);
    }
}
