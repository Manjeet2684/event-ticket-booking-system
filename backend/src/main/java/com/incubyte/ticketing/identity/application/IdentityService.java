package com.incubyte.ticketing.identity.application;

import com.incubyte.ticketing.identity.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityService {
    private final UserStore users;
    private final PasswordEncoder passwords;
    private final TokenIssuer tokens;
    private final String dummyHash;

    public IdentityService(UserStore users, PasswordEncoder passwords, TokenIssuer tokens) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        // Unknown accounts still incur the cost of a password verification.
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public Optional<User> register(Registration request) {
        var user = newUser(request, User.Role.USER);
        return users.insertIfAbsent(user) ? Optional.of(user) : Optional.empty();
    }

    @Transactional
    public void seedAdmin(Registration request) {
        if (users.insertIfAbsent(newUser(request, User.Role.ADMIN))) return;
        var existing = users.findByEmail(request.email()).orElseThrow();
        if (existing.role() != User.Role.ADMIN) {
            throw new IllegalStateException("The configured admin email belongs to a non-admin account.");
        }
    }

    private User newUser(Registration request, User.Role role) {
        return new User(UUID.randomUUID(), request.name(), request.email(),
                passwords.encode(request.password()), role);
    }

    public Optional<TokenIssuer.Session> login(String email, String password) {
        if (!Registration.validPassword(password)) return Optional.empty();
        var user = users.findByEmail(User.normalizeEmail(email));
        if (!passwords.matches(password, user.map(User::passwordHash).orElse(dummyHash))) {
            return Optional.empty();
        }
        return user.map(u -> tokens.issue(u.id(), u.role()));
    }
}
