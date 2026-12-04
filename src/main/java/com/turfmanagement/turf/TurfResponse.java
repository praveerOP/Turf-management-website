package com.turfmanagement.turf;

import java.math.BigDecimal;

public record TurfResponse(Long id, String name, String sport, String size, BigDecimal pricePerHour, String description) {

    static TurfResponse from(Turf t) {
        return new TurfResponse(t.getId(), t.getName(), t.getSport(), t.getSize(), t.getPricePerHour(), t.getDescription());
    }
}
