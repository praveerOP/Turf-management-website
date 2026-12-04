package com.turfmanagement.booking;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Bookings are whole hours: a start hour (venue-local) and a duration. The server computes the end and the price. */
public record CreateBookingRequest(
        @NotNull Long turfId,
        @NotBlank @Size(max = 100) String customerName,
        @NotBlank @Email @Size(max = 254) String customerEmail,
        @NotBlank @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "must be a valid phone number") String customerPhone,
        @NotNull LocalDate date,
        @NotNull @Min(0) @Max(23) Integer startHour,
        @NotNull @Min(1) @Max(12) Integer hours) {
}
