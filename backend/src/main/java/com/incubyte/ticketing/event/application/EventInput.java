package com.incubyte.ticketing.event.application;

import com.incubyte.ticketing.event.domain.Event;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

public record EventInput(
        @NotNull @Pattern(regexp = "[A-Z0-9-]{3,30}") String eventCode,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 150) String venue,
        @NotBlank @Size(max = 50) String category,
        @NotNull @Future OffsetDateTime startsAt,
        @NotNull @DecimalMin("0") @DecimalMax("1000000") @Digits(integer = 7, fraction = 2) BigDecimal ticketPrice,
        @Min(0) @Max(Event.CAPACITY) Integer seatsAvailable) {

    public EventInput {
        if (eventCode != null) eventCode = eventCode.strip().toUpperCase(Locale.ROOT);
        if (name != null) name = name.strip();
        if (venue != null) venue = venue.strip();
        if (category != null) category = category.strip().toUpperCase(Locale.ROOT);
        if (startsAt != null) startsAt = startsAt.truncatedTo(ChronoUnit.MICROS);
    }
}
