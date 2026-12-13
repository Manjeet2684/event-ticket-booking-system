package com.incubyte.ticketing.event.application;

import com.incubyte.ticketing.event.domain.Event;
import com.incubyte.ticketing.shared.errors.RuleViolation;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class EventService implements EventInventory {
    private final EventStore store;
    private final Clock clock;

    public EventService(EventStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    public Event create(EventInput input) {
        if (input.seatsAvailable() == null) throw new RuleViolation(400, "SEATS_REQUIRED", "Enter the seat count.");
        var now = now();
        validateStart(input, now);
        return store.insert(input, now);
    }

    @Transactional(readOnly = true)
    public List<Event> search(EventSearch search) {
        search.validate();
        return store.search(search, now());
    }

    public Event update(UUID id, EventInput input) {
        var event = store.lock(id, false);
        var now = checkUpcoming(event);
        validateStart(input, now);
        if (input.seatsAvailable() != null && input.seatsAvailable() != event.seatsAvailable()) {
            throw new RuleViolation(400, "USE_ADD_SEATS", "Use add-seats to change capacity.");
        }
        return store.update(id, input, now);
    }

    private void validateStart(EventInput input, OffsetDateTime now) {
        if (!input.startsAt().isAfter(now)) {
            throw new RuleViolation(400, "INVALID_START", "Choose a future start time.");
        }
    }

    public Event add(UUID id, int seats) {
        var event = store.lock(id, false);
        var now = checkUpcoming(event);
        if (seats < 1 || seats > Event.CAPACITY - event.totalSeats()) {
            throw new RuleViolation(400, "INVALID_CAPACITY", "Total capacity must not exceed 100,000 seats.");
        }
        return store.add(id, seats, now);
    }

    @Override
    public OffsetDateTime lockUpcoming(UUID id) {
        return checkUpcoming(store.lock(id, false));
    }

    @Override
    public java.math.BigDecimal take(UUID id, int tickets, OffsetDateTime now) {
        return store.take(id, tickets, now);
    }

    @Override
    public void restore(UUID id, int tickets, OffsetDateTime now) {
        store.restore(id, tickets, now);
    }

    private OffsetDateTime checkUpcoming(Event event) {
        var now = now();
        if (event.started(now)) throw new RuleViolation(409, "EVENT_STARTED", "The event has already started.");
        return now;
    }

    public void delete(UUID id) {
        var event = store.lock(id, true);
        if (event.seatsAvailable() < event.totalSeats()) {
            throw new RuleViolation(409, "EVENT_HAS_BOOKINGS", "Cancel confirmed bookings before deleting this event.");
        }
        store.delete(id, now());
    }
}
