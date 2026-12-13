package com.incubyte.ticketing.identity;

import com.incubyte.ticketing.PostgresTestConfiguration;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@Import({PostgresTestConfiguration.class, AccessPolicyTest.Probe.class})
class AccessPolicyTest {
    @LocalServerPort int port;
    @Value("${JWT_SECRET}") String secret;

    // A test-only handler distinguishes a permitted request from a missing route.
    @TestComponent
    @RestController
    static class Probe {
        @RequestMapping({"/api/events", "/api/events/42", "/api/events/42/add-seats",
                "/api/events/42/book", "/api/bookings/me", "/api/bookings/42/cancel", "/private"})
        String reached() {
            return "allowed";
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST /api/events", "PUT /api/events/42", "DELETE /api/events/42",
            "POST /api/events/42/add-seats"})
    void requiresAnAdministratorForInventoryWrites(String route) throws Exception {
        denied(route, null, 401);
        denied(route, token(c -> c.claim("scope", "ADMIN")), 403);
        assertEquals(200, send(route, token(c -> c.claim("role", "ADMIN"))).statusCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET /api/events", "POST /api/events/42/book", "GET /api/bookings/me",
            "POST /api/bookings/42/cancel", "GET /private"})
    void protectsOtherRoutesWithoutCreatingSessions(String route) throws Exception {
        denied(route, null, 401);
        var response = send(route, token(c -> {}));
        assertEquals(200, response.statusCode());
        assertTrue(response.headers().allValues("Set-Cookie").isEmpty());
    }

    @Test
    void rejectsInvalidTokensWithTheSameProblemFormat() throws Exception {
        String route = "GET /private";
        denied(route, "malformed", 401);
        denied(route, token(c -> c.issuer("elsewhere")), 401);
        denied(route, token(c -> c.audience("another-api")), 401);
        denied(route, token(c -> c.subject("invalid")), 401);
        denied(route, token(c -> c.subject(null)), 401);
        denied(route, token(c -> c.claim("role", null)), 401);
        denied(route, token(c -> c.claim("role", "USER ADMIN")), 401);
        denied(route, token(c -> c.issueTime(null)), 401);
        denied(route, token(c -> c.issueTime(Date.from(Instant.now().plusSeconds(30)))), 401);
        denied(route, token(c -> c.expirationTime(Date.from(Instant.now().minusSeconds(1)))), 401);
        denied(route, token(c -> c.expirationTime(null)), 401);
        denied(route, token(c -> c.expirationTime(Date.from(Instant.now().plusSeconds(7200)))), 401);
        var otherKey = Base64.getDecoder().decode(secret);
        otherKey[0] ^= 1;
        secret = Base64.getEncoder().encodeToString(otherKey);
        denied(route, token(c -> {}), 401);
    }

    @Test
    void allowsOnlyTheConfiguredFrontendOrigin() throws Exception {
        var allowed = preflight("http://localhost:5173");
        assertEquals(200, allowed.statusCode());
        assertEquals("http://localhost:5173", allowed.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
        var refused = preflight("https://unrelated.example");
        assertEquals(403, refused.statusCode());
        assertTrue(refused.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
        assertTrue(refused.headers().allValues("Access-Control-Allow-Origin").isEmpty());
    }

    private HttpResponse<String> preflight(String origin) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/events"))
                .header("Origin", origin).header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build();
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private void denied(String route, String token, int status) throws Exception {
        var response = send(route, token);
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"),
                "Security failure must have a problem+json response");
        var problem = new JsonMapper().readTree(response.body());
        assertEquals(status, problem.get("status").asInt());
        assertEquals(status == 401 ? "UNAUTHORIZED" : "FORBIDDEN", problem.get("code").asString());
        if (status == 401) assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElseThrow());
        if (token != null) assertFalse(response.body().contains(token));
    }

    private HttpResponse<String> send(String route, String token) throws Exception {
        var parts = route.split(" ");
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + parts[1]))
                .method(parts[0], HttpRequest.BodyPublishers.noBody());
        if (token != null) request.header("Authorization", "Bearer " + token);
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private String token(Consumer<JWTClaimsSet.Builder> change) throws Exception {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString())
                .issuer("ticketing").audience("ticketing-api").claim("role", "USER")
                .issueTime(Date.from(now.minusSeconds(60))).expirationTime(Date.from(now.plusSeconds(60)));
        change.accept(claims);
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims.build());
        jwt.sign(new MACSigner(Base64.getDecoder().decode(secret)));
        return jwt.serialize();
    }
}
