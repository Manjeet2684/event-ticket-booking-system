package com.incubyte.ticketing.booking.adapter.in.web;

import com.incubyte.ticketing.booking.application.BookingService;
import com.incubyte.ticketing.booking.domain.Booking;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class BookingController {
    private final BookingService bookings;
    private final Clock clock;

    BookingController(BookingService bookings, Clock clock) {
        this.bookings = bookings;
        this.clock = clock;
    }

    record Order(@NotNull @Positive Integer tickets) {}
    record View(UUID id, UUID eventId, int tickets, BigDecimal unitPrice, BigDecimal totalPrice, String status,
                OffsetDateTime bookedAt, OffsetDateTime cancelledAt, Booking.Summary event, boolean cancellable) {}

    private View view(Booking b) {
        return new View(b.id(), b.eventId(), b.tickets(), b.unitPrice(), b.totalPrice(), b.status(), b.bookedAt(),
                b.cancelledAt(), b.event(), b.cancellable(OffsetDateTime.now(clock)));
    }

    @PostMapping("/events/{id}/book")
    @ResponseStatus(HttpStatus.CREATED)
    View book(Principal principal, @PathVariable UUID id, @Valid @RequestBody Order order) {
        return view(bookings.book(UUID.fromString(principal.getName()), id, order.tickets()));
    }

    @PostMapping("/bookings/{id}/cancel")
    View cancel(Principal principal, @PathVariable UUID id) {
        return view(bookings.cancel(UUID.fromString(principal.getName()), id));
    }

    @GetMapping("/bookings/me")
    List<View> mine(Principal principal) {
        return bookings.mine(UUID.fromString(principal.getName())).stream().map(this::view).toList();
    }
}
