package com.turfmanagement.booking;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.Map;

/**
 * Pushes slot changes to browsers. AFTER_COMMIT means clients are never told about a booking
 * that was rolled back, and a client that re-fetches availability always sees the new row.
 */
@Component
public class BookingNotifier {

    private final SimpMessagingTemplate messaging;

    public BookingNotifier(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    @TransactionalEventListener
    public void onBookingChanged(BookingChangedEvent event) {
        messaging.convertAndSend("/topic/turfs/" + event.turfId() + "/slots",
                Map.of("turfId", event.turfId(), "date", event.date().toString()));
        messaging.convertAndSend("/topic/activity", Map.of("message", event.message(), "at", Instant.now().toString()));
    }
}
