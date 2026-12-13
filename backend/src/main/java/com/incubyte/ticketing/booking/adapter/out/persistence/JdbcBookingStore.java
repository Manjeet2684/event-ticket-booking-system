package com.incubyte.ticketing.booking.adapter.out.persistence;

import com.incubyte.ticketing.booking.application.BookingStore;
import com.incubyte.ticketing.booking.domain.Booking;
import com.incubyte.ticketing.shared.errors.RuleViolation;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcBookingStore implements BookingStore {
    private static final String SELECT = """
            SELECT b.*, e.event_code, e.name, e.venue, e.category, e.starts_at
            FROM bookings b JOIN events e ON e.id = b.event_id
            """;
    private static final RowMapper<Booking> ROW = (rs, index) -> new Booking(
            rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getObject("event_id", UUID.class),
            rs.getInt("tickets"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("total_price"),
            rs.getString("status"), rs.getObject("booked_at", OffsetDateTime.class),
            rs.getObject("cancelled_at", OffsetDateTime.class),
            new Booking.Summary(rs.getString("event_code"), rs.getString("name"), rs.getString("venue"),
                    rs.getString("category"), rs.getObject("starts_at", OffsetDateTime.class)));

    private final JdbcClient jdbc;

    JdbcBookingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Booking insert(UUID userId, UUID eventId, int tickets, BigDecimal unitPrice, OffsetDateTime now) {
        var id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO bookings (id, user_id, event_id, tickets, unit_price, total_price, status, booked_at)
                VALUES (?, ?, ?, ?, ?, ?, 'CONFIRMED', ?)
                """).params(id, userId, eventId, tickets, unitPrice, unitPrice.multiply(BigDecimal.valueOf(tickets)), now)
                .update();
        return get(id);
    }

    @Override
    public Booking get(UUID id) {
        return jdbc.sql(SELECT + " WHERE b.id = ?").param(id).query(ROW).optional()
                .orElseThrow(() -> new RuleViolation(404, "BOOKING_NOT_FOUND", "Booking not found."));
    }

    @Override
    public boolean cancel(UUID id, OffsetDateTime now) {
        return jdbc.sql("""
                UPDATE bookings SET status = 'CANCELLED', cancelled_at = ?
                WHERE id = ? AND status = 'CONFIRMED'
                """).params(now, id).update() == 1;
    }

    @Override
    public List<Booking> forUser(UUID userId) {
        return jdbc.sql(SELECT + " WHERE b.user_id = ? ORDER BY b.booked_at DESC, b.id")
                .param(userId).query(ROW).list();
    }
}
