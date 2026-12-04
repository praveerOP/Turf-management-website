package com.turfmanagement.turf;

import com.turfmanagement.booking.AvailabilityResponse;
import com.turfmanagement.booking.BookingService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/turfs")
public class TurfController {

    private final TurfService turfService;
    private final BookingService bookingService;

    public TurfController(TurfService turfService, BookingService bookingService) {
        this.turfService = turfService;
        this.bookingService = bookingService;
    }

    @GetMapping
    public List<TurfResponse> list() {
        return turfService.listActive();
    }

    @GetMapping("/{id}")
    public TurfResponse get(@PathVariable long id) {
        return TurfResponse.from(turfService.getActive(id));
    }

    /** Hour-by-hour availability of one turf on one day. */
    @GetMapping("/{id}/availability")
    public AvailabilityResponse availability(@PathVariable long id,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookingService.availability(id, date);
    }
}
