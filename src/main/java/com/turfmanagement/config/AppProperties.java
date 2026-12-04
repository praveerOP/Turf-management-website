package com.turfmanagement.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;

@ConfigurationProperties(prefix = "app")
public record AppProperties(ZoneId zone, Booking booking, Lock lock, Duration cacheTtl) {

    /** Opening hours are [openHour, closeHour): the last slot starts at closeHour - 1. */
    public record Booking(int openHour, int closeHour, int maxHours, int daysAhead) {
    }

    /** ttl: how long a lock lives if its holder dies; maxWait: how long a request waits for a busy lock. */
    public record Lock(Duration ttl, Duration maxWait) {
    }
}
