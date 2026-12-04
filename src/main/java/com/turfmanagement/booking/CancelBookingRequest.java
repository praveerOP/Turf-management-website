package com.turfmanagement.booking;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** The booking id is unguessable; the email is a second factor so a leaked id alone cannot cancel. */
public record CancelBookingRequest(@NotBlank @Email String customerEmail) {
}
