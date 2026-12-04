package com.turfmanagement.booking;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "booking")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private Long turfId;
    private String customerName;
    private String customerEmail;
    private String customerPhone;
    /** Venue-local wall-clock time. */
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private int hours;
    /** Price snapshot: later price changes never alter an existing bill. */
    private BigDecimal pricePerHour;
    private BigDecimal totalAmount;
    @Enumerated(EnumType.STRING)
    private BookingStatus status;
    private Instant createdAt;
    private Instant cancelledAt;

    protected Booking() {
    }

    static Booking confirmed(long turfId, String name, String email, String phone,
                             LocalDateTime start, int hours, BigDecimal pricePerHour, BigDecimal total, Instant now) {
        Booking b = new Booking();
        b.turfId = turfId;
        b.customerName = name;
        b.customerEmail = email;
        b.customerPhone = phone;
        b.startTime = start;
        b.endTime = start.plusHours(hours);
        b.hours = hours;
        b.pricePerHour = pricePerHour;
        b.totalAmount = total;
        b.status = BookingStatus.CONFIRMED;
        b.createdAt = now;
        return b;
    }

    public UUID getId() { return id; }
    public Long getTurfId() { return turfId; }
    public String getCustomerName() { return customerName; }
    public String getCustomerEmail() { return customerEmail; }
    public String getCustomerPhone() { return customerPhone; }
    public LocalDateTime getStartTime() { return startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public int getHours() { return hours; }
    public BigDecimal getPricePerHour() { return pricePerHour; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public BookingStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCancelledAt() { return cancelledAt; }
}
