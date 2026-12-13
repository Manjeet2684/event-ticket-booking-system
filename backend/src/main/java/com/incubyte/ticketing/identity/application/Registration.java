package com.incubyte.ticketing.identity.application;

import com.incubyte.ticketing.identity.domain.User;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

public record Registration(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 254) String email,
        String password) {

    public Registration {
        name = name == null ? "" : name.strip();
        email = User.normalizeEmail(email);
    }

    static boolean validPassword(String password) {
        if (password == null || password.length() > 72 || password.isBlank()) return false;
        int bytes = password.getBytes(StandardCharsets.UTF_8).length;
        return bytes >= 8 && bytes <= 72;
    }

    public Map<String, String> errors(Validator validator) {
        var errors = new TreeMap<String, String>();
        validator.validate(this).forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        if (!validPassword(password)) {
            errors.put("password", "Use a nonblank password of 8 to 72 UTF-8 bytes.");
        }
        return errors;
    }

    @Override
    public String toString() {
        return "Registration[redacted]";
    }
}
