package com.incubyte.ticketing.event.adapter.out.persistence;

import com.incubyte.ticketing.event.application.*;
import com.incubyte.ticketing.event.domain.Event;
import com.incubyte.ticketing.shared.errors.RuleViolation;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcEventStore implements EventStore {
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final String COLUMNS =
            "id, event_code, name, venue, category, starts_at, ticket_price, total_seats, seats_available";
    private final JdbcClient jdbc;

    JdbcEventStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Event insert(EventInput input, OffsetDateTime now) {
        return save("""
                INSERT INTO events (event_code, name, venue, category, starts_at, ticket_price,
                                    created_at, updated_at, total_seats, seats_available, id)
                VALUES (:eventCode, :name, :venue, :category, :startsAt, :ticketPrice,
                        :now, :now, :seatsAvailable, :seatsAvailable, :id)
                """, UUID.randomUUID(), input, now);
    }

    @Override
    public Event update(UUID id, EventInput input, OffsetDateTime now) {
        return save("""
                UPDATE events SET event_code = :eventCode, name = :name, venue = :venue,
                    category = :category, starts_at = :startsAt, ticket_price = :ticketPrice, updated_at = :now
                WHERE id = :id
                """, id, input, now);
    }

    private Event save(String sql, UUID id, EventInput input, OffsetDateTime now) {
        try {
            return jdbc.sql(sql + " RETURNING " + COLUMNS).param("eventCode", input.eventCode())
                    .param("name", input.name()).param("venue", input.venue()).param("category", input.category())
                    .param("startsAt", input.startsAt()).param("ticketPrice", input.ticketPrice())
                    .param("seatsAvailable", input.seatsAvailable())
                    .param("id", id).param("now", now).query(Event.class).single();
        } catch (DuplicateKeyException conflict) {
            throw new RuleViolation(409, "DUPLICATE_EVENT_CODE", "This event code is already in use.");
        }
    }

    @Override
    public List<Event> search(EventSearch f, OffsetDateTime now) {
        var sql = new StringBuilder("SELECT " + COLUMNS + " FROM events WHERE deleted_at IS NULL AND starts_at > ?");
        var values = new ArrayList<Object>();
        values.add(now);
        // strpos treats percent and underscore as literal text.
        filter(sql, values, "strpos(lower(name),lower(?)) > 0", f.name());
        filter(sql, values, "strpos(lower(venue),lower(?)) > 0", f.venue());
        filter(sql, values, "strpos(lower(category),lower(?)) > 0", f.category());
        filter(sql, values, "ticket_price >= ?", f.minPrice());
        filter(sql, values, "ticket_price <= ?", f.maxPrice());
        if (f.dateFrom() != null) filter(sql, values, "starts_at >= ?", f.dateFrom().atStartOfDay(INDIA).toOffsetDateTime());
        if (f.dateTo() != null) filter(sql, values, "starts_at < ?", f.dateTo().plusDays(1).atStartOfDay(INDIA).toOffsetDateTime());
        return jdbc.sql(sql + " ORDER BY starts_at, id").params(values).query(Event.class).list();
    }

    private static void filter(StringBuilder sql, List<Object> values, String condition, Object value) {
        if (value != null) {
            sql.append(" AND ").append(condition);
            values.add(value);
        }
    }

    @Override
    public Event lock(UUID id, boolean deleting) {
        var mode = deleting ? " FOR UPDATE" : " FOR NO KEY UPDATE";
        return jdbc.sql("SELECT " + COLUMNS + " FROM events WHERE id = ? AND deleted_at IS NULL" + mode)
                .param(id).query(Event.class).optional()
                .orElseThrow(() -> new RuleViolation(404, "EVENT_NOT_FOUND", "Event not found."));
    }

    @Override
    public Event add(UUID id, int seats, OffsetDateTime now) {
        return jdbc.sql("""
                UPDATE events SET total_seats = total_seats + ?, seats_available = seats_available + ?, updated_at = ?
                WHERE id = ? RETURNING
                """ + COLUMNS).params(seats, seats, now, id).query(Event.class).single();
    }

    @Override
    public java.math.BigDecimal take(UUID id, int tickets, OffsetDateTime now) {
        return jdbc.sql("""
                UPDATE events SET seats_available = seats_available - ?, updated_at = ?
                WHERE id = ? AND deleted_at IS NULL AND starts_at > ? AND seats_available >= ?
                RETURNING ticket_price
                """).params(tickets, now, id, now, tickets).query(java.math.BigDecimal.class).optional()
                .orElseThrow(() -> new RuleViolation(409, "INSUFFICIENT_SEATS", "Not enough seats remain."));
    }

    @Override
    public void restore(UUID id, int tickets, OffsetDateTime now) {
        int changed = jdbc.sql("UPDATE events SET seats_available = seats_available + ?, updated_at = ? WHERE id = ?")
                .params(tickets, now, id).update();
        if (changed != 1) throw new IllegalStateException("Locked event disappeared");
    }

    @Override
    public void delete(UUID id, OffsetDateTime now) {
        boolean history = jdbc.sql("SELECT EXISTS (SELECT 1 FROM bookings WHERE event_id = ?)")
                .param(id).query(Boolean.class).single();
        if (history) {
            jdbc.sql("UPDATE events SET deleted_at = ?, updated_at = ? WHERE id = ?").params(now, now, id).update();
        } else {
            jdbc.sql("DELETE FROM events WHERE id = ?").param(id).update();
        }
    }
}
