package com.turfmanagement.shop;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Clients send only ids and quantities; prices always come from the database. */
public record CreateOrderRequest(
        @NotBlank @Size(max = 100) String customerName,
        @NotBlank @Email @Size(max = 254) String customerEmail,
        @NotBlank @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$", message = "must be a valid phone number") String customerPhone,
        @NotEmpty @Size(max = 20) List<@Valid @NotNull Line> items) {

    public record Line(@NotNull Long equipmentId, @NotNull @Min(1) @Max(20) Integer quantity) {
    }
}
