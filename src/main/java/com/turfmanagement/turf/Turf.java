package com.turfmanagement.turf;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "turf")
public class Turf {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String sport;
    private String size;
    private BigDecimal pricePerHour;
    private String description;
    private boolean active;

    protected Turf() {
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getSport() { return sport; }
    public String getSize() { return size; }
    public BigDecimal getPricePerHour() { return pricePerHour; }
    public String getDescription() { return description; }
    public boolean isActive() { return active; }
}
