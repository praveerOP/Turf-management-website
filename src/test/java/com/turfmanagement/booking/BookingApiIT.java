package com.turfmanagement.booking;

import com.turfmanagement.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BookingApiIT extends IntegrationTest {

    @Autowired TestRestTemplate http;

    @Test
    void createBooking_returns201WithServerComputedBill() {
        ResponseEntity<Map> res = http.postForEntity("/api/bookings", booking("2030-07-03", 18, 2), Map.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(res.getHeaders().getLocation()).isNotNull();
        assertThat(res.getBody()).containsEntry("totalAmount", 100.0)   // 2h x $50
                .containsEntry("endTime", "2030-07-03T20:00:00")
                .containsEntry("customerEmail", "sam@example.com")       // normalised
                .containsEntry("status", "CONFIRMED");
    }

    @Test
    void invalidPayload_returns400WithFieldErrors() {
        ResponseEntity<Map> res = http.postForEntity("/api/bookings",
                Map.of("turfId", 1, "customerEmail", "not-an-email", "customerPhone", "abc", "hours", 0), Map.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat((Map<String, String>) res.getBody().get("errors"))
                .containsKeys("customerName", "customerEmail", "customerPhone", "date", "startHour", "hours");
    }

    @Test
    void businessRules_returns422() {
        assertThat(post(booking("2030-07-03", 22, 2)).getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY); // past closing
        assertThat(post(booking("2030-07-03", 5, 1)).getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);  // before opening
        assertThat(post(booking("2030-07-01", 7, 1)).getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);  // already started
        assertThat(post(booking("2030-07-03", 10, 5)).getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY); // > max hours
        assertThat(post(booking("2030-09-01", 10, 1)).getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY); // too far ahead
    }

    @Test
    void unknownTurf_returns404() {
        Map<String, Object> body = new java.util.HashMap<>(booking("2030-07-03", 10, 1));
        body.put("turfId", 999);
        assertThat(post(body).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void availabilityReflectsBookingsAndCancellations() {
        String id = (String) post(booking("2030-07-03", 18, 2)).getBody().get("id");

        assertThat(bookedHours()).containsExactly(18, 19);

        ResponseEntity<Map> wrongEmail = http.postForEntity("/api/bookings/" + id + "/cancel",
                Map.of("customerEmail", "someone@else.com"), Map.class);
        assertThat(wrongEmail.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<Map> cancel = http.postForEntity("/api/bookings/" + id + "/cancel",
                Map.of("customerEmail", "sam@example.com"), Map.class);
        assertThat(cancel.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancel.getBody()).containsEntry("status", "CANCELLED");
        assertThat(bookedHours()).isEmpty();

        ResponseEntity<Map> again = http.postForEntity("/api/bookings/" + id + "/cancel",
                Map.of("customerEmail", "sam@example.com"), Map.class);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // The freed slot can be booked again.
        assertThat(post(booking("2030-07-03", 18, 2)).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void lookupByEmail() {
        post(booking("2030-07-03", 8, 1));
        List<?> mine = http.getForObject("/api/bookings?email=SAM@example.com", List.class);
        assertThat(mine).hasSize(1);
        assertThat(http.getForEntity("/api/bookings?email=nope", Map.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private ResponseEntity<Map> post(Map<String, Object> body) {
        return http.postForEntity("/api/bookings", body, Map.class);
    }

    private List<Integer> bookedHours() {
        Map<?, ?> availability = http.getForObject("/api/turfs/1/availability?date=2030-07-03", Map.class);
        return ((List<Map<String, Object>>) availability.get("slots")).stream()
                .filter(s -> Boolean.TRUE.equals(s.get("booked")))
                .map(s -> (Integer) s.get("hour"))
                .toList();
    }

    private static Map<String, Object> booking(String date, int startHour, int hours) {
        return Map.of("turfId", 1, "customerName", "Sam", "customerEmail", "Sam@Example.COM",
                "customerPhone", "+1 555 123 4567", "date", date, "startHour", startHour, "hours", hours);
    }
}
