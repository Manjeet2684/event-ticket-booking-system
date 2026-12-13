package com.incubyte.ticketing;

import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {
    @Bean
    DynamicPropertyRegistrar isolatedCredentials() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return properties -> {
            properties.add("JWT_SECRET", () -> Base64.getEncoder().encodeToString(key));
            properties.add("ADMIN_EMAIL", () -> "");
            properties.add("ADMIN_PASSWORD", () -> "");
        };
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17.11");
    }
}
