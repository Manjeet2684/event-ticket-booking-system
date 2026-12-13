package com.incubyte.ticketing.identity.application;

import com.incubyte.ticketing.identity.domain.User;
import java.util.Optional;

public interface UserStore {
    boolean insertIfAbsent(User user);
    Optional<User> findByEmail(String email);
}
