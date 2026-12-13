package com.incubyte.ticketing.event.application;

import com.incubyte.ticketing.event.domain.Event;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface EventStore {
    Event insert(EventInput input, OffsetDateTime now);
    List<Event> search(EventSearch filters, OffsetDateTime now);
    Event lock(UUID id, boolean deleting);
    Event update(UUID id, EventInput input, OffsetDateTime now);
    Event add(UUID id, int seats, OffsetDateTime now);
    java.math.BigDecimal take(UUID id, int tickets, OffsetDateTime now);
    void restore(UUID id, int tickets, OffsetDateTime now);
    void delete(UUID id, OffsetDateTime now);
}
