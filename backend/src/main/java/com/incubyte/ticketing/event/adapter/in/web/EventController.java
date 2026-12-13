package com.incubyte.ticketing.event.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.incubyte.ticketing.event.application.*;
import com.incubyte.ticketing.event.domain.Event;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events")
class EventController {
    private final EventService events;
    private final Clock clock;

    EventController(EventService events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    record View(@JsonUnwrapped Event event, boolean bookable) {}
    record Addition(@NotNull @Positive Integer seats) {}

    private View view(Event event) {
        return new View(event, event.seatsAvailable() > 0 && !event.started(OffsetDateTime.now(clock)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    View create(@Valid @RequestBody EventInput input) {
        return view(events.create(input));
    }

    @GetMapping({"", "/search"})
    List<View> list(@ModelAttribute EventSearch search) {
        return events.search(search).stream().map(this::view).toList();
    }

    @PutMapping("/{id}")
    View update(@PathVariable UUID id, @Valid @RequestBody EventInput input) {
        return view(events.update(id, input));
    }

    @PostMapping("/{id}/add-seats")
    View add(@PathVariable UUID id, @Valid @RequestBody Addition input) {
        return view(events.add(id, input.seats()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        events.delete(id);
    }
}
