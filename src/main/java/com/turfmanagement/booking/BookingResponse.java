package com.turfmanagement.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/** Doubles as the invoice: price snapshot, hours and total are all server-computed. */
public record BookingResponse(UUID id, Long turfId, String turfName, String customerName, String customerEmail,
                              String customerPhone, LocalDateTime startTime, LocalDateTime endTime, int hours,
                              BigDecimal pricePerHour, BigDecimal totalAmount, BookingStatus status, Instant createdAt) {

    static BookingResponse from(Booking b, String turfName) {
        return new BookingResponse(b.getId(), b.getTurfId(), turfName, b.getCustomerName(), b.getCustomerEmail(),
                b.getCustomerPhone(), b.getStartTime(), b.getEndTime(), b.getHours(), b.getPricePerHour(),
                b.getTotalAmount(), b.getStatus(), b.getCreatedAt());
    }
}
