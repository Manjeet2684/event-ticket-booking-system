package com.incubyte.ticketing.booking.application;

import com.incubyte.ticketing.booking.domain.Booking;
import com.incubyte.ticketing.event.application.EventInventory;
import com.incubyte.ticketing.shared.errors.RuleViolation;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class BookingService {
    private final BookingStore bookings;
    private final EventInventory inventory;

    public BookingService(BookingStore bookings, EventInventory inventory) {
        this.bookings = bookings;
        this.inventory = inventory;
    }

    public Booking book(UUID userId, UUID eventId, int tickets) {
        if (tickets < 1) throw new RuleViolation(400, "INVALID_COUNT", "Choose at least one ticket.");
        var now = inventory.lockUpcoming(eventId);
        var price = inventory.take(eventId, tickets, now);
        return bookings.insert(userId, eventId, tickets, price, now);
    }

    public Booking cancel(UUID userId, UUID id) {
        var booking = bookings.get(id);
        if (!booking.userId().equals(userId)) {
            throw new RuleViolation(403, "FORBIDDEN", "Only the owner can cancel this booking.");
        }
        if (booking.cancelledAt() != null) throw alreadyCancelled();
        var now = inventory.lockUpcoming(booking.eventId());
        if (!bookings.cancel(id, now)) throw alreadyCancelled();
        inventory.restore(booking.eventId(), booking.tickets(), now);
        return bookings.get(id);
    }

    private RuleViolation alreadyCancelled() {
        return new RuleViolation(409, "ALREADY_CANCELLED", "This booking was already cancelled.");
    }

    @Transactional(readOnly = true)
    public List<Booking> mine(UUID userId) {
        return bookings.forUser(userId);
    }
}
