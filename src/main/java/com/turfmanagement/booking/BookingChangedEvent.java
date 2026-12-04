package com.turfmanagement.booking;

import java.time.LocalDate;

/** Published inside the transaction; pushed to WebSocket clients only after commit. */
public record BookingChangedEvent(long turfId, LocalDate date, String message) {
}
