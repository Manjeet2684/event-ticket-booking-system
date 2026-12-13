package com.incubyte.ticketing.booking.application;

import com.incubyte.ticketing.booking.domain.Booking;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface BookingStore {
    Booking insert(UUID userId, UUID eventId, int tickets, BigDecimal unitPrice, OffsetDateTime now);
    Booking get(UUID id);
    boolean cancel(UUID id, OffsetDateTime now);
    List<Booking> forUser(UUID userId);
}
