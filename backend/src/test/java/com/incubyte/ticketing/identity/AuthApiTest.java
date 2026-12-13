package com.incubyte.ticketing.identity;

import com.incubyte.ticketing.PostgresTestConfiguration;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@Import(PostgresTestConfiguration.class)
@Sql(statements = "DELETE FROM users WHERE email = 'sam@example.org'", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class AuthApiTest {
    private static final String EMAIL = "sam@example.org";
    private static final String PASSWORD = "a unique test passphrase";
    private final JsonMapper json = new JsonMapper();

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired JwtDecoder decoder;

    @Test
    void registersAnOrdinaryUserAndIssuesAnHourLongTokenForTheStoredIdentity() throws Exception {
        var registered = register("  Sam@Example.ORG ", PASSWORD);
        assertEquals(201, registered.statusCode());
        var body = json.readTree(registered.body());
        assertEquals(4, body.size());
        assertEquals("Sam", body.get("name").asString());
        assertEquals(EMAIL, body.get("email").asString());
        assertEquals("USER", body.get("role").asString());
        var id = UUID.fromString(body.get("id").asString());
        var hash = jdbc.sql("SELECT password_hash FROM users WHERE id = ? AND email = ? AND role = 'USER'")
                .params(id, EMAIL).query(String.class).single();
        assertTrue(new BCryptPasswordEncoder().matches(PASSWORD, hash));

        var login = login(" SAM@example.org ", PASSWORD);
        assertEquals(200, login.statusCode());
        var session = json.readTree(login.body());
        assertEquals(3, session.size());
        assertEquals("USER", session.get("role").asString());
        var encoded = session.get("token").asString();
        assertEquals(id.toString(), decoder.decode(encoded).getSubject());
        var token = SignedJWT.parse(encoded);
        var claims = token.getJWTClaimsSet();
        assertEquals("HS256", token.getHeader().getAlgorithm().getName());
        assertEquals(id.toString(), claims.getSubject());
        assertEquals("ticketing", claims.getIssuer());
        assertEquals(List.of("ticketing-api"), claims.getAudience());
        assertEquals("USER", claims.getStringClaim("role"));
        assertEquals(3600, Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant()).toSeconds());
        assertEquals(claims.getExpirationTime().toInstant().toString(), session.get("expiresAt").asString());
        for (var text : List.of(registered.body(), login.body(), claims.toString())) {
            assertFalse(text.contains(PASSWORD) || text.contains(hash) || text.contains("password"));
        }
    }

    @Test
    void rejectsDuplicatesAfterNormalization() throws Exception {
        assertEquals(201, register(EMAIL, PASSWORD).statusCode());
        problem(register("Sam@EXAMPLE.org", PASSWORD), 409, "EMAIL_ALREADY_EXISTS");
    }

    @Test
    void simultaneousRegistrationsCreateOneAccount() throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var attempts = List.of(EMAIL, "SAM@example.org").stream().map(email -> pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return register(email, PASSWORD).statusCode();
            })).toList();
            var statuses = List.of(attempts.getFirst().get(20, TimeUnit.SECONDS),
                    attempts.getLast().get(20, TimeUnit.SECONDS));
            assertEquals(List.of(201, 409), statuses.stream().sorted().toList());
        }
        assertEquals(1, jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single());
    }

    @Test
    void reportsEveryInvalidFieldAndDoesNotAcceptARole() throws Exception {
        var invalid = post("register", Map.of("name", "  ", "email", "invalid", "password", "short"));
        var fields = problem(invalid, 400, "VALIDATION_FAILED").get("errors");
        assertTrue(fields.has("name") && fields.has("email") && fields.has("password"));
        var elevated = post("register", Map.of("name", "Sam", "email", EMAIL, "password", PASSWORD, "role", "ADMIN"));
        problem(elevated, 400, "INVALID_REQUEST");
        problem(post("register", Map.of("name", "Sam", "email", EMAIL, "password", 12345678)), 400, "INVALID_REQUEST");
        problem(post("register", Map.of()), 400, "VALIDATION_FAILED");
        assertEquals(0, jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single());
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 8, 72, 73})
    void validatesUtf8BytesWithoutTruncatingPasswords(int length) throws Exception {
        var password = "é".repeat(length / 2) + "a".repeat(length % 2);
        if (length == 7 || length == 73) {
            problem(register(EMAIL, password), 400, "VALIDATION_FAILED");
        } else {
            assertEquals(201, register(EMAIL, password).statusCode());
            assertEquals(200, login(EMAIL, password).statusCode());
            if (length == 72) problem(login(EMAIL, password + "a"), 401, "INVALID_CREDENTIALS");
        }
    }

    @Test
    void wrongPasswordAndUnknownAccountAreIndistinguishable() throws Exception {
        assertEquals(201, register(EMAIL, PASSWORD).statusCode());
        var wrong = problem(login(EMAIL, "different"), 401, "INVALID_CREDENTIALS");
        var missing = problem(login("absent@example.org", PASSWORD), 401, "INVALID_CREDENTIALS");
        assertEquals(wrong, missing);
        problem(post("login", Map.of()), 401, "INVALID_CREDENTIALS");
    }

    private HttpResponse<String> register(String email, String password) throws Exception {
        return post("register", Map.of("name", " Sam ", "email", email, "password", password));
    }

    private HttpResponse<String> login(String email, String password) throws Exception {
        return post("login", Map.of("email", email, "password", password));
    }

    private HttpResponse<String> post(String action, Map<String, ?> body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/" + action))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private JsonNode problem(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/problem+json"));
        var problem = json.readTree(response.body());
        assertEquals(status, problem.get("status").asInt());
        assertEquals(code, problem.get("code").asString());
        assertFalse(response.body().contains(PASSWORD));
        return problem;
    }
}
