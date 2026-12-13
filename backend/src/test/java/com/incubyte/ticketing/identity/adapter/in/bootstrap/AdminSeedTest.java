package com.incubyte.ticketing.identity.adapter.in.bootstrap;

import com.incubyte.ticketing.PostgresTestConfiguration;
import com.incubyte.ticketing.identity.application.IdentityService;
import com.incubyte.ticketing.identity.application.UserStore;
import com.incubyte.ticketing.identity.domain.User;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        useMainMethod = SpringBootTest.UseMainMethod.ALWAYS,
        properties = {"test.admin.email=ADMIN@example.org", "test.admin.password=only-for-this-test"})
@Import(PostgresTestConfiguration.class)
@Transactional
class AdminSeedTest {
    private static final String EMAIL = "admin@example.org";

    @Autowired UserStore users;
    @Autowired IdentityService identity;
    @Autowired JdbcClient jdbc;
    @Autowired AdminSeeder seeder;
    @Autowired Validator validator;

    @Test
    void seedsOnceAndPreservesTheOriginalCredentials() {
        var seeded = users.findByEmail(EMAIL).orElseThrow();
        assertEquals(User.Role.ADMIN, seeded.role());
        assertEquals(User.Role.ADMIN, identity.login(EMAIL, "only-for-this-test").orElseThrow().role());
        seeder.afterSingletonsInstantiated();
        assertEquals(seeded, users.findByEmail(EMAIL).orElseThrow());
        assertEquals(1, jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single());
    }

    @Test
    void rejectsAnExistingOrdinaryAccountWithoutChangingIt() {
        jdbc.sql("UPDATE users SET role = 'USER' WHERE email = ?").param(EMAIL).update();
        var ordinary = users.findByEmail(EMAIL).orElseThrow();
        assertThrows(IllegalStateException.class, seeder::afterSingletonsInstantiated);
        assertEquals(ordinary, users.findByEmail(EMAIL).orElseThrow());
    }

    @ParameterizedTest
    @CsvSource({"'',valid-passphrase", "other@example.org,''", "other@example.org,short",
            "invalid-email,valid-passphrase"})
    void rejectsIncompleteOrInvalidConfiguration(String email, String password) {
        var invalid = new AdminSeeder(identity, validator, email, password);
        assertThrows(IllegalStateException.class, invalid::afterSingletonsInstantiated);
        assertEquals(1, jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single());
    }
}
