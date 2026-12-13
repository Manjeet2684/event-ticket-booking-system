package com.incubyte.ticketing;

import com.incubyte.ticketing.identity.application.TokenIssuer;
import com.incubyte.ticketing.identity.domain.User.Role;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@Import(PostgresTestConfiguration.class)
abstract class TicketingApi {
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired TokenIssuer issuer;
    final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    final JsonMapper json = new JsonMapper();
    final UUID userId = UUID.randomUUID();
    String user, admin;

    @BeforeEach
    void tokens() {
        admin = issuer.issue(UUID.randomUUID(), Role.ADMIN).token();
        user = issuer.issue(userId, Role.USER).token();
        jdbc.sql("INSERT INTO users VALUES (?, ?, 'hash', 'Sam', 'USER', now())")
                .params(userId, userId + "@example.org").update();
    }

    @AfterEach
    void clearFixtures() {
        client.close();
        jdbc.sql("DELETE FROM bookings").update();
        jdbc.sql("DELETE FROM events").update();
        jdbc.sql("DELETE FROM users WHERE id = ?").param(userId).update();
    }

    Map<String, Object> event(String code, int seats) {
        return new HashMap<>(Map.of("eventCode", code, "name", "Studio 100%_live", "venue", "Bengaluru",
                "category", " Workshop ", "startsAt", "2099-01-01T18:29:59Z",
                "ticketPrice", 120.50, "seatsAvailable", seats));
    }

    String create(String code, int seats) {
        return "/events/" + api(201, admin, "POST", "/events", event(code, seats)).get("id").asString();
    }

    HttpResponse<String> request(String token, String method, String path, Object body) {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api" + path))
                .timeout(Duration.ofSeconds(40)).header("Content-Type", "application/json");
        if (token != null) builder.header("Authorization", "Bearer " + token);
        var req = builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        try {
            return client.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    JsonNode api(int expected, String token, String method, String path, Object body) {
        var r = request(token, method, path, body);
        assertEquals(expected, r.statusCode(), () -> method + " " + path + " " + r.body());
        if (expected == 204) return null;
        var result = json.readTree(r.body());
        if (expected >= 400) assertTrue(result.has("code"), r.body());
        return result;
    }
}
