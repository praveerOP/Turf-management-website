package com.turfmanagement.shop;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record CancelOrderRequest(@NotBlank @Email String customerEmail) {
}
