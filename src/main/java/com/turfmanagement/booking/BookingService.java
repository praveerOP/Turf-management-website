package com.turfmanagement.booking;

import com.turfmanagement.common.BusinessRuleException;
import com.turfmanagement.common.ConflictException;
import com.turfmanagement.common.Money;
import com.turfmanagement.common.NotFoundException;
import com.turfmanagement.config.AppProperties;
import com.turfmanagement.lock.RedisLockService;
import com.turfmanagement.turf.Turf;
import com.turfmanagement.turf.TurfResponse;
import com.turfmanagement.turf.TurfService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Booking flow, three layers deep against double booking:
 * <ol>
 *   <li>Redis lock per turf per day serialises competing requests across app instances.</li>
 *   <li>Inside the lock, a transaction checks for overlap and inserts.</li>
 *   <li>A PostgreSQL exclusion constraint rejects any overlapping CONFIRMED row regardless,
 *       e.g. if a lock lease expired mid-request or Redis was down.</li>
 * </ol>
 * The transaction commits before the lock is released, so the next lock holder always sees the new row.
 */
@Service
public class BookingService {

    private static final String OVERLAP_CONSTRAINT = "booking_no_overlap";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US);

    private final BookingRepository bookings;
    private final TurfService turfService;
    private final RedisLockService locks;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final AppProperties.Booking rules;
    private final Clock clock;

    public BookingService(BookingRepository bookings, TurfService turfService, RedisLockService locks,
                          TransactionTemplate tx, ApplicationEventPublisher events, AppProperties props, Clock clock) {
        this.bookings = bookings;
        this.turfService = turfService;
        this.locks = locks;
        this.tx = tx;
        this.events = events;
        this.rules = props.booking();
        this.clock = clock;
    }

    public BookingResponse create(CreateBookingRequest req) {
        Turf turf = turfService.getActive(req.turfId());
        LocalDateTime start = req.date().atTime(req.startHour(), 0);
        validateWindow(req.date(), req.startHour(), req.hours(), start);

        BigDecimal total = Money.round(turf.getPricePerHour().multiply(BigDecimal.valueOf(req.hours())));
        String lockKey = "lock:booking:turf:" + turf.getId() + ":" + req.date();
        try {
            Booking saved = locks.withLock(lockKey, () -> tx.execute(status -> {
                if (bookings.existsOverlapping(turf.getId(), start, start.plusHours(req.hours()))) {
                    throw new ConflictException("That slot is already booked. Please pick another time.");
                }
                Booking b = bookings.saveAndFlush(Booking.confirmed(turf.getId(), req.customerName().trim(),
                        normaliseEmail(req.customerEmail()), req.customerPhone().trim(), start, req.hours(),
                        turf.getPricePerHour(), total, clock.instant()));
                events.publishEvent(new BookingChangedEvent(turf.getId(), req.date(),
                        turf.getName() + " booked for " + describe(b)));
                return b;
            }));
            return BookingResponse.from(saved, turf.getName());
        } catch (DataIntegrityViolationException e) {
            if (isOverlapViolation(e)) {
                throw new ConflictException("That slot is already booked. Please pick another time.", e);
            }
            throw e;
        }
    }

    @Transactional
    public BookingResponse cancel(UUID id, String email) {
        Booking b = bookings.findById(id)
                .filter(found -> found.getCustomerEmail().equals(normaliseEmail(email)))
                .orElseThrow(() -> new NotFoundException("Booking not found"));
        if (!b.getStartTime().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("Bookings can only be cancelled before they start.");
        }
        if (bookings.cancelIfConfirmed(id, clock.instant()) == 0) {
            throw new ConflictException("Booking is already cancelled.");
        }
        Booking cancelled = bookings.findById(id).orElseThrow();
        String turfName = turfName(cancelled.getTurfId());
        events.publishEvent(new BookingChangedEvent(cancelled.getTurfId(), cancelled.getStartTime().toLocalDate(),
                turfName + " is free again for " + describe(cancelled)));
        return BookingResponse.from(cancelled, turfName);
    }

    @Transactional(readOnly = true)
    public BookingResponse get(UUID id) {
        Booking b = bookings.findById(id).orElseThrow(() -> new NotFoundException("Booking not found"));
        return BookingResponse.from(b, turfName(b.getTurfId()));
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> findByEmail(String email) {
        Map<Long, String> names = turfNames();
        return bookings.findByCustomerEmailOrderByStartTimeDesc(normaliseEmail(email)).stream()
                .map(b -> BookingResponse.from(b, names.getOrDefault(b.getTurfId(), "Turf #" + b.getTurfId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse availability(long turfId, LocalDate date) {
        turfService.getActive(turfId);
        LocalDateTime dayOpen = date.atTime(rules.openHour(), 0);
        LocalDateTime dayClose = date.atTime(rules.closeHour(), 0);
        List<Booking> taken = bookings.findConfirmedBetween(turfId, dayOpen, dayClose);
        LocalDateTime now = LocalDateTime.now(clock);

        List<AvailabilityResponse.Slot> slots = new ArrayList<>();
        for (int hour = rules.openHour(); hour < rules.closeHour(); hour++) {
            LocalDateTime slotStart = date.atTime(hour, 0);
            LocalDateTime slotEnd = slotStart.plusHours(1);
            boolean booked = taken.stream().anyMatch(b -> b.getStartTime().isBefore(slotEnd) && b.getEndTime().isAfter(slotStart));
            slots.add(new AvailabilityResponse.Slot(hour, booked, !slotStart.isAfter(now)));
        }
        return new AvailabilityResponse(turfId, date, rules.openHour(), rules.closeHour(), rules.maxHours(), slots);
    }

    private void validateWindow(LocalDate date, int startHour, int hours, LocalDateTime start) {
        if (hours > rules.maxHours()) {
            throw new BusinessRuleException("A booking can be at most " + rules.maxHours() + " hours.");
        }
        if (startHour < rules.openHour() || startHour + hours > rules.closeHour()) {
            throw new BusinessRuleException("Bookings must be within opening hours (%02d:00–%02d:00)."
                    .formatted(rules.openHour(), rules.closeHour()));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!start.isAfter(now)) {
            throw new BusinessRuleException("That start time has already passed.");
        }
        if (date.isAfter(now.toLocalDate().plusDays(rules.daysAhead()))) {
            throw new BusinessRuleException("Bookings open " + rules.daysAhead() + " days in advance.");
        }
    }

    private static boolean isOverlapViolation(DataIntegrityViolationException e) {
        Throwable t = e;
        while (t != null) {
            if (t.getMessage() != null && t.getMessage().contains(OVERLAP_CONSTRAINT)) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    private static String normaliseEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String describe(Booking b) {
        return "%s, %02d:00–%02d:00".formatted(DAY.format(b.getStartTime()), b.getStartTime().getHour(), b.getEndTime().getHour());
    }

    private Map<Long, String> turfNames() {
        return turfService.listActive().stream().collect(Collectors.toMap(TurfResponse::id, TurfResponse::name, (a, b) -> a));
    }

    private String turfName(long turfId) {
        return turfNames().getOrDefault(turfId, "Turf #" + turfId);
    }
}
