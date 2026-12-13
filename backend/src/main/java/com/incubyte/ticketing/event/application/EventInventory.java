package com.incubyte.ticketing.event.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public interface EventInventory {
    OffsetDateTime lockUpcoming(UUID id);
    BigDecimal take(UUID id, int tickets, OffsetDateTime now);
    void restore(UUID id, int tickets, OffsetDateTime now);
}
