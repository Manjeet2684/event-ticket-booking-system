package com.incubyte.ticketing.identity.adapter.in.bootstrap;

import com.incubyte.ticketing.identity.application.IdentityService;
import com.incubyte.ticketing.identity.application.Registration;
import jakarta.validation.Validator;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class AdminSeeder implements SmartInitializingSingleton {
    private final IdentityService identity;
    private final Validator validator;
    private final Registration admin;

    AdminSeeder(IdentityService identity, Validator validator,
                @Value("${ADMIN_EMAIL:}") String email, @Value("${ADMIN_PASSWORD:}") String password) {
        this.identity = identity;
        this.validator = validator;
        this.admin = new Registration("Administrator", email, password);
    }

    @Override
    public void afterSingletonsInstantiated() {
        if (admin.email().isEmpty() && admin.password().isEmpty()) return;
        if (!admin.errors(validator).isEmpty()) {
            throw new IllegalStateException("Provide both a valid ADMIN_EMAIL and an 8–72 byte ADMIN_PASSWORD.");
        }
        identity.seedAdmin(admin);
    }
}
