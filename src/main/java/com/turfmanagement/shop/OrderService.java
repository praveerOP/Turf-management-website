package com.turfmanagement.shop;

import com.turfmanagement.common.ConflictException;
import com.turfmanagement.common.Money;
import com.turfmanagement.common.NotFoundException;
import com.turfmanagement.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class OrderService {

    static final BigDecimal TAX_RATE = new BigDecimal("0.10");

    private final OrderRepository orders;
    private final EquipmentRepository equipment;
    private final Clock clock;

    public OrderService(OrderRepository orders, EquipmentRepository equipment, Clock clock) {
        this.orders = orders;
        this.equipment = equipment;
        this.clock = clock;
    }

    /**
     * All-or-nothing: each line is a conditional decrement; if any line lacks stock the exception
     * rolls back every earlier decrement. Lines are processed in id order so two orders touching
     * the same items always lock rows in the same order and cannot deadlock.
     */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.EQUIPMENT, allEntries = true)
    public OrderResponse create(CreateOrderRequest req) {
        Map<Long, Integer> quantities = new TreeMap<>();
        req.items().forEach(line -> quantities.merge(line.equipmentId(), line.quantity(), Integer::sum));

        CustomerOrder order = new CustomerOrder(req.customerName().trim(), normaliseEmail(req.customerEmail()),
                req.customerPhone().trim(), clock.instant());
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> line : quantities.entrySet()) {
            Equipment item = equipment.findById(line.getKey())
                    .orElseThrow(() -> new NotFoundException("Equipment " + line.getKey() + " not found"));
            if (equipment.decrementStock(item.getId(), line.getValue()) == 0) {
                throw new ConflictException("Not enough stock for " + item.getName() + ".");
            }
            BigDecimal lineTotal = Money.round(item.getPrice().multiply(BigDecimal.valueOf(line.getValue())));
            order.addItem(new OrderItem(order, item, line.getValue(), lineTotal));
            subtotal = subtotal.add(lineTotal);
        }
        BigDecimal tax = Money.round(subtotal.multiply(TAX_RATE));
        order.setTotals(Money.round(subtotal), tax, Money.round(subtotal.add(tax)));
        return OrderResponse.from(orders.save(order));
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.EQUIPMENT, allEntries = true)
    public OrderResponse cancel(UUID id, String email) {
        CustomerOrder order = orders.findById(id)
                .filter(o -> o.getCustomerEmail().equals(normaliseEmail(email)))
                .orElseThrow(() -> new NotFoundException("Order not found"));
        List<OrderItem> items = List.copyOf(order.getItems());
        if (orders.cancelIfPlaced(id) == 0) {
            throw new ConflictException("Order is already cancelled.");
        }
        items.forEach(i -> equipment.incrementStock(i.getEquipmentId(), i.getQuantity()));
        return OrderResponse.from(orders.findById(id).orElseThrow());
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        return orders.findById(id).map(OrderResponse::from).orElseThrow(() -> new NotFoundException("Order not found"));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findByEmail(String email) {
        return orders.findByCustomerEmailOrderByCreatedAtDesc(normaliseEmail(email)).stream().map(OrderResponse::from).toList();
    }

    private static String normaliseEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
