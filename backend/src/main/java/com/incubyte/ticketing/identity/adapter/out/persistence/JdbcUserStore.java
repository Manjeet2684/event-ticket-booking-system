package com.incubyte.ticketing.identity.adapter.out.persistence;

import com.incubyte.ticketing.identity.application.UserStore;
import com.incubyte.ticketing.identity.domain.User;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcUserStore implements UserStore {
    private final JdbcClient jdbc;

    JdbcUserStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insertIfAbsent(User user) {
        return jdbc.sql("""
                INSERT INTO users (id, name, email, password_hash, role, created_at)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (email) DO NOTHING
                """)
                .params(user.id(), user.name(), user.email(), user.passwordHash(), user.role().name())
                .update() == 1;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return jdbc.sql("SELECT id, name, email, password_hash, role FROM users WHERE email = ?")
                .param(email).query(User.class).optional();
    }
}
