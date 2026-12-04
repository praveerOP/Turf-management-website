package com.turfmanagement.shop;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(UUID id, String customerName, String customerEmail, String customerPhone, List<Item> items,
                            BigDecimal subtotal, BigDecimal tax, BigDecimal totalAmount, OrderStatus status, Instant createdAt) {

    public record Item(Long equipmentId, String equipmentName, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    static OrderResponse from(CustomerOrder o) {
        List<Item> items = o.getItems().stream()
                .map(i -> new Item(i.getEquipmentId(), i.getEquipmentName(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal()))
                .toList();
        return new OrderResponse(o.getId(), o.getCustomerName(), o.getCustomerEmail(), o.getCustomerPhone(), items,
                o.getSubtotal(), o.getTax(), o.getTotalAmount(), o.getStatus(), o.getCreatedAt());
    }
}
