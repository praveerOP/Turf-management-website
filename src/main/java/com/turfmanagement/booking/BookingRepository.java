package com.turfmanagement.booking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    /** Half-open intervals [start, end) overlap iff a.start < b.end and a.end > b.start. */
    @Query("""
            select count(b) > 0 from Booking b
            where b.turfId = :turfId and b.status = com.turfmanagement.booking.BookingStatus.CONFIRMED
              and b.startTime < :end and b.endTime > :start
            """)
    boolean existsOverlapping(@Param("turfId") long turfId,
                              @Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end);

    @Query("""
            select b from Booking b
            where b.turfId = :turfId and b.status = com.turfmanagement.booking.BookingStatus.CONFIRMED
              and b.startTime < :to and b.endTime > :from
            order by b.startTime
            """)
    List<Booking> findConfirmedBetween(@Param("turfId") long turfId,
                                       @Param("from") LocalDateTime from,
                                       @Param("to") LocalDateTime to);

    List<Booking> findByCustomerEmailOrderByStartTimeDesc(String email);

    /** Conditional update: of two concurrent cancels exactly one sees "1 row updated". */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Booking b set b.status = com.turfmanagement.booking.BookingStatus.CANCELLED, b.cancelledAt = :now
            where b.id = :id and b.status = com.turfmanagement.booking.BookingStatus.CONFIRMED
            """)
    int cancelIfConfirmed(@Param("id") UUID id, @Param("now") Instant now);
}
