package com.incubyte.ticketing.identity.adapter.out.security;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtConfigurationTest {
    @Test
    void rejectsMissingMalformedAndShortSecretsBeforeIssuingTokens() {
        var configuration = new JwtConfiguration();
        assertThrows(IllegalStateException.class, () -> configuration.signingKey(""));
        assertThrows(IllegalStateException.class, () -> configuration.signingKey("not base64"));
        assertThrows(IllegalStateException.class, () -> configuration.signingKey(randomKey(31)));
        assertEquals(32, configuration.signingKey(randomKey(32)).getEncoded().length);
    }

    private String randomKey(int bytes) {
        var key = new byte[bytes];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
