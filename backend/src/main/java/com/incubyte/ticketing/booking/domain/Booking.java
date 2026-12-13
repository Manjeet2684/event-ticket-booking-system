package com.incubyte.ticketing.booking.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Booking(UUID id, UUID userId, UUID eventId, int tickets, BigDecimal unitPrice, BigDecimal totalPrice,
                      String status, OffsetDateTime bookedAt, OffsetDateTime cancelledAt, Summary event) {
    public record Summary(String eventCode, String name, String venue, String category, OffsetDateTime startsAt) {}

    public boolean cancellable(OffsetDateTime now) {
        return cancelledAt == null && event.startsAt().isAfter(now);
    }
}
