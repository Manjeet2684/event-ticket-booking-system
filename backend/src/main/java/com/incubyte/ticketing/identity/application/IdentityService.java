package com.incubyte.ticketing.identity.application;

import com.incubyte.ticketing.identity.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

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
        var user = new User(UUID.randomUUID(), request.name(), request.email(),
                passwords.encode(request.password()), User.Role.USER);
        return users.insertIfAbsent(user) ? Optional.of(user) : Optional.empty();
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
