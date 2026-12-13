package com.incubyte.ticketing.event.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Event(UUID id, String eventCode, String name, String venue, String category,
                    OffsetDateTime startsAt, BigDecimal ticketPrice, int totalSeats, int seatsAvailable) {
    public static final int CAPACITY = 100000;

    public boolean started(OffsetDateTime now) {
        return !startsAt.isAfter(now);
    }
}
