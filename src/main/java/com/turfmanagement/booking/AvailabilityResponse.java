package com.turfmanagement.booking;

import java.time.LocalDate;
import java.util.List;

public record AvailabilityResponse(long turfId, LocalDate date, int openHour, int closeHour, int maxHours, List<Slot> slots) {

    /** One bookable hour starting at {@code hour}. */
    public record Slot(int hour, boolean booked, boolean past) {
        public boolean available() {
            return !booked && !past;
        }
    }
}
