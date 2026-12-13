package com.incubyte.ticketing;

import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.*;

@Import(BookingApiTest.TimeConfig.class)
class BookingApiTest extends TicketingApi {
    @Autowired PlatformTransactionManager transactions;
    @Autowired TestClock clock;

    @TestConfiguration(proxyBeanMethods = false)
    static class TimeConfig {
        @Bean @Primary TestClock testClock() { return new TestClock(); }
    }

    static class TestClock extends Clock {
        volatile Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        public Instant instant() { return now; }
    }

    private String buy(String path, int n) {
        var response = api(201, user, "POST", path + "/book", Map.of("tickets", n));
        assertEquals("CONFIRMED", response.get("status").asString());
        assertEquals(n, response.get("tickets").asInt());
        assertTrue(response.has("bookedAt"));
        return "/bookings/" + response.get("id").asString() + "/cancel";
    }

    private void inventory(int total, int remaining, int sold) {
        var counts = jdbc.sql("""
                SELECT e.total_seats, e.seats_available, coalesce(sum(b.tickets),0) AS sold
                FROM events e LEFT JOIN bookings b ON e.id = b.event_id AND b.status = 'CONFIRMED'
                GROUP BY e.id
                """).query((rs, i) -> List.of(rs.getInt(1), rs.getInt(2), rs.getInt(3))).single();
        assertEquals(List.of(total, remaining, sold), counts);
        assertEquals(counts.getFirst(), counts.get(1) + counts.get(2));
    }

    @Test
    void snapshotsPricesRestrictsOwnershipAndKeepsCancelledHistory() {
        var path = create("art", 3);
        var cancel = buy(path, 2);
        inventory(3, 1, 2);
        api(409, admin, "DELETE", path, null);
        var edit = event("art", 1);
        edit.put("ticketPrice", 500);
        api(200, admin, "PUT", path, edit);
        api(200, admin, "POST", path + "/add-seats", Map.of("seats", 1));
        inventory(4, 2, 2);
        assertTrue(api(200, admin, "GET", "/bookings/me", null).isEmpty());
        var history = api(200, user, "GET", "/bookings/me", null).get(0);
        assertEquals(new BigDecimal("241"), history.get("totalPrice").decimalValue().stripTrailingZeros());
        assertEquals(120.50, history.get("unitPrice").asDouble());
        assertTrue(history.get("cancellable").asBoolean());
        assertEquals("ART", history.get("event").get("eventCode").asString());
        api(403, admin, "POST", cancel, null);
        api(401, null, "POST", cancel, null);
        api(401, null, "GET", "/bookings/me", null);
        assertEquals("CANCELLED", api(200, user, "POST", cancel, null).get("status").asString());
        api(409, user, "POST", cancel, null);
        inventory(4, 4, 0);
        api(204, admin, "DELETE", path, null);
        api(404, user, "POST", path + "/book", Map.of("tickets", 1));
        assertTrue(api(200, user, "GET", "/events", null).isEmpty());
        api(409, admin, "POST", "/events", event("ART", 2));
        var cancelled = api(200, user, "GET", "/bookings/me", null).get(0);
        assertFalse(cancelled.get("cancellable").asBoolean());
        assertTrue(cancelled.get("cancelledAt").isString());
    }

    @Test
    void invalidCountsNeverMutateSeats() {
        var book = create("art", 2) + "/book";
        api(401, null, "POST", book, Map.of("tickets", 1));
        for (Object bad : new Object[]{null, "2", 1.5, 1.0, 0, -1, false, Long.MAX_VALUE}) {
            api(400, user, "POST", book, Collections.singletonMap("tickets", bad));
        }
        api(400, user, "POST", book, Map.of());
        api(409, user, "POST", book, Map.of("tickets", 3));
        api(404, user, "POST", "/bookings/" + UUID.randomUUID() + "/cancel", null);
        inventory(2, 2, 0);
    }

    @Test
    void simultaneousRequestsCannotOversell() throws Exception {
        var book = create("race", 10) + "/book";
        var results = race(100, i -> request(user, "POST", book, Map.of("tickets", 1)).statusCode());
        assertEquals(10, Collections.frequency(results, 201));
        assertEquals(90, Collections.frequency(results, 409));
        inventory(10, 0, 10);
    }

    @Test
    void simultaneousCancellationsRestoreExactlyOnce() throws Exception {
        var cancel = buy(create("race", 3), 2);
        assertEquals(List.of(200, 409), race(2, i -> request(user, "POST", cancel, null).statusCode()));
        inventory(3, 3, 0);
    }

    @Test
    void deletionAndBookingHaveOnlyTwoConsistentOutcomes() throws Exception {
        var path = create("race", 1);
        var results = race(2, i -> {
            if (i == 0) return request(admin, "DELETE", path, null).statusCode();
            var r = request(user, "POST", path + "/book", Map.of("tickets", 1));
            if (r.statusCode() == 404) assertEquals("EVENT_NOT_FOUND", json.readTree(r.body()).get("code").asString());
            return r.statusCode();
        });
        if (results.equals(List.of(201, 409))) {
            inventory(1, 0, 1);
        } else {
            assertEquals(List.of(204, 404), results);
            assertEquals(0, jdbc.sql("SELECT count(*) FROM events").query(Integer.class).single());
            assertEquals(0, jdbc.sql("SELECT count(*) FROM bookings").query(Integer.class).single());
        }
    }

    private List<Integer> race(int n, IntFunction<Integer> attempt) throws Exception {
        var gate = new CyclicBarrier(n);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<Integer>>();
            for (int i = 0; i < n; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    gate.await(15, TimeUnit.SECONDS);
                    return attempt.apply(index);
                }));
            }
            var results = new ArrayList<Integer>();
            for (var future : futures) results.add(future.get(50, TimeUnit.SECONDS));
            return results.stream().sorted().toList();
        }
    }

    @Test
    void rollbackRestoresTheFirstWriteWhenTheSecondFails() {
        var path = create("art", 1);
        jdbc.sql("ALTER TABLE bookings ADD CONSTRAINT fail_insert CHECK (false) NOT VALID").update();
        try {
            assertEquals(500, request(user, "POST", path + "/book", Map.of("tickets", 1)).statusCode());
            inventory(1, 1, 0);
        } finally {
            jdbc.sql("ALTER TABLE bookings DROP CONSTRAINT fail_insert").update();
        }
        var cancel = buy(path, 1);
        jdbc.sql("ALTER TABLE events ADD CONSTRAINT fail_release CHECK (seats_available = 0)").update();
        try {
            assertEquals(500, request(user, "POST", cancel, null).statusCode());
            inventory(1, 0, 1);
        } finally {
            jdbc.sql("ALTER TABLE events DROP CONSTRAINT fail_release").update();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void waitingAcrossTheExactStartRejectsTheWrite(boolean cancellation) throws Exception {
        var path = create("art", 2);
        var action = cancellation ? buy(path, 1) : path + "/book";
        var start = clock.instant().plusSeconds(30);
        jdbc.sql("UPDATE events SET starts_at = ?").param(start.atOffset(ZoneOffset.UTC)).update();
        try (var pool = Executors.newSingleThreadExecutor()) {
            var waiting = new TransactionTemplate(transactions).execute(tx -> {
                int holder = jdbc.sql("SELECT pg_backend_pid() FROM events FOR UPDATE").query(Integer.class).single();
                var future = pool.submit(() -> request(user, "POST", action, cancellation ? null : Map.of("tickets", 1)));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_locks WHERE NOT granted AND ? = ANY(pg_blocking_pids(pid)))")
                        .param(holder).query(Boolean.class).single()) {
                    assertTrue(!future.isDone() && System.nanoTime() < deadline, "Writer never waited on the event lock");
                }
                clock.now = start;
                return future;
            });
            var response = waiting.get(15, TimeUnit.SECONDS);
            assertEquals(409, response.statusCode());
            assertEquals("EVENT_STARTED", json.readTree(response.body()).get("code").asString());
        }
        inventory(2, cancellation ? 1 : 2, cancellation ? 1 : 0);
        if (cancellation) assertFalse(api(200, user, "GET", "/bookings/me", null).get(0).get("cancellable").asBoolean());
    }
}
