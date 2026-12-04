package com.turfmanagement.shop;

import java.math.BigDecimal;

public record EquipmentResponse(Long id, String name, String category, String description, BigDecimal price, int stock) {

    static EquipmentResponse from(Equipment e) {
        return new EquipmentResponse(e.getId(), e.getName(), e.getCategory(), e.getDescription(), e.getPrice(), e.getStock());
    }
}
