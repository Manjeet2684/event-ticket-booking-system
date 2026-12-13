package com.incubyte.ticketing.identity.adapter.in.web;

import com.incubyte.ticketing.identity.application.IdentityService;
import com.incubyte.ticketing.identity.application.Registration;
import com.incubyte.ticketing.identity.domain.User;
import com.incubyte.ticketing.shared.errors.Problems;
import jakarta.validation.Validator;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final IdentityService identity;
    private final Validator validator;

    AuthController(IdentityService identity, Validator validator) {
        this.identity = identity;
        this.validator = validator;
    }

    @PostMapping("/register")
    ResponseEntity<?> register(@RequestBody Registration request) {
        var errors = request.errors(validator);
        if (!errors.isEmpty()) {
            var problem = Problems.of(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Check the indicated fields.");
            problem.setProperty("errors", errors);
            return ResponseEntity.of(problem).build();
        }
        var result = identity.register(request);
        if (result.isEmpty()) {
            return ResponseEntity.of(Problems.of(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
                    "This email is already registered.")).build();
        }
        var user = result.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new Profile(user.id(), user.name(), user.email(), user.role()));
    }

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody Login request) {
        var session = identity.login(request.email(), request.password());
        if (session.isEmpty()) {
            return ResponseEntity.of(Problems.of(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Invalid email or password.")).build();
        }
        return ResponseEntity.ok(session.get());
    }

    record Profile(UUID id, String name, String email, User.Role role) {}

    record Login(String email, String password) {
        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }
}
