package com.incubyte.ticketing;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@Import(PostgresTestConfiguration.class)
@Transactional
class DatabaseSchemaTest {
    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void insertMaximumBooking() {
        jdbc.sql("""
                INSERT INTO users (id, email, name, password_hash, role, created_at)
                VALUES (gen_random_uuid(), 'user@example.org', 'Sam', 'hash', 'USER', now())
                """).update();
        jdbc.sql("""
                INSERT INTO events (id, event_code, name, venue, category, starts_at,
                                    ticket_price, total_seats, seats_available, created_at, updated_at)
                VALUES (gen_random_uuid(), 'ART-1', 'Ceramics', 'Studio', 'WORKSHOP', now(),
                        1000000, 100000, 0, now(), now())
                """).update();
        jdbc.sql("""
                INSERT INTO bookings (id, user_id, event_id, tickets, unit_price, total_price, status, booked_at)
                SELECT gen_random_uuid(), u.id, e.id, 100000, e.ticket_price, 100000000000, 'CONFIRMED', now()
                FROM users u CROSS JOIN events e
                """).update();
    }

    @Test
    void preservesTheLargestPermittedTotalAndAcceptsConsistentCancellation() {
        assertEquals(new BigDecimal("100000000000.00"),
                jdbc.sql("SELECT total_price FROM bookings").query(BigDecimal.class).single());
        assertEquals(1, jdbc.sql("UPDATE bookings SET status = 'CANCELLED', cancelled_at = now()").update());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE users SET role = 'OWNER'",
            "UPDATE users SET email = 'User@example.org'",
            "UPDATE users SET email = ' user@example.org'",
            "UPDATE users SET password_hash = NULL",
            "INSERT INTO users (id, email, password_hash, name, role, created_at) " +
                    "SELECT gen_random_uuid(), email, password_hash, name, role, created_at FROM users",
            "UPDATE events SET event_code = 'art-1'",
            "UPDATE events SET category = ' '",
            "UPDATE events SET seats_available = -1",
            "UPDATE events SET seats_available = 100001",
            "UPDATE events SET total_seats = 100001",
            "UPDATE events SET ticket_price = 1000000.01",
            "UPDATE events SET ticket_price = -0.01",
            "UPDATE bookings SET tickets = 0, total_price = 0",
            "UPDATE bookings SET tickets = 100001, unit_price = 0, total_price = 0",
            "UPDATE bookings SET unit_price = -1, total_price = -100000",
            "UPDATE bookings SET total_price = 10",
            "UPDATE bookings SET status = 'PENDING'",
            "UPDATE bookings SET status = 'CANCELLED'",
            "UPDATE bookings SET cancelled_at = now()",
            "UPDATE bookings SET user_id = NULL",
            "UPDATE bookings SET event_id = gen_random_uuid()",
            "DELETE FROM users",
            "DELETE FROM events"
    })
    void rejectsInvalidData(String statement) {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql(statement).update());
    }

    @Test
    void rejectsDuplicateNormalizedCodes() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql("""
                INSERT INTO events (id, event_code, name, venue, category, starts_at,
                                    ticket_price, total_seats, seats_available, created_at, updated_at)
                SELECT gen_random_uuid(), event_code, name, venue, category, starts_at,
                       ticket_price, total_seats, seats_available, created_at, updated_at FROM events
                """).update());
    }
}
