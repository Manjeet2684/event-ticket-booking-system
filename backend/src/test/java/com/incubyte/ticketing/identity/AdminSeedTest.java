package com.incubyte.ticketing.identity;

import com.incubyte.ticketing.PostgresTestConfiguration;
import com.incubyte.ticketing.identity.application.IdentityService;
import com.incubyte.ticketing.identity.application.UserStore;
import com.incubyte.ticketing.identity.domain.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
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
    @Autowired ApplicationContext context;

    @Test
    void seedsOnceAndPreservesTheOriginalCredentials() {
        var seeded = users.findByEmail(EMAIL).orElseThrow();
        assertEquals(User.Role.ADMIN, seeded.role());
        assertEquals(User.Role.ADMIN, identity.login(EMAIL, "only-for-this-test").orElseThrow().role());
        runSeed();
        assertEquals(seeded, users.findByEmail(EMAIL).orElseThrow());
        assertEquals(1, jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single());
    }

    @Test
    void rejectsAnExistingOrdinaryAccountWithoutChangingIt() {
        jdbc.sql("UPDATE users SET role = 'USER' WHERE email = ?").param(EMAIL).update();
        var ordinary = users.findByEmail(EMAIL).orElseThrow();
        assertThrows(IllegalStateException.class, this::runSeed);
        assertEquals(ordinary, users.findByEmail(EMAIL).orElseThrow());
    }

    private void runSeed() {
        context.getBean("adminSeeder", SmartInitializingSingleton.class).afterSingletonsInstantiated();
    }
}
