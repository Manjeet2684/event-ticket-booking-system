package com.incubyte.ticketing.event.application;

import com.incubyte.ticketing.shared.errors.RuleViolation;
import java.math.BigDecimal;
import java.time.LocalDate;

public record EventSearch(String name, String venue, String category, LocalDate dateFrom, LocalDate dateTo,
                          BigDecimal minPrice, BigDecimal maxPrice) {
    public void validate() {
        if ((dateFrom != null && dateTo != null && dateFrom.isAfter(dateTo))
                || (minPrice != null && minPrice.signum() < 0) || (maxPrice != null && maxPrice.signum() < 0)
                || (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0)) {
            throw new RuleViolation(400, "INVALID_RANGE", "Check the date and price ranges.");
        }
    }
}
