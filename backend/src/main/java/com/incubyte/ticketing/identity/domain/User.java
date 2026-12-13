package com.incubyte.ticketing.identity.domain;

import java.util.Locale;
import java.util.UUID;

public record User(UUID id, String name, String email, String passwordHash, Role role) {
    public enum Role { USER, ADMIN }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return "User[id=" + id + ", role=" + role + "]";
    }
}
