package com.incubyte.ticketing.identity.application;

import com.incubyte.ticketing.identity.domain.User.Role;
import java.time.Instant;
import java.util.UUID;

public interface TokenIssuer {
    Session issue(UUID subject, Role role);

    record Session(String token, Instant expiresAt, Role role) {
        @Override
        public String toString() {
            return "Session[expiresAt=" + expiresAt + ", role=" + role + "]";
        }
    }
}
