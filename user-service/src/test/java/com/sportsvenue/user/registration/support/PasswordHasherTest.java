package com.sportsvenue.user.registration.support;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void hashesWithBcryptCostTen() {
        String password = "example-password-123";
        String hash = hasher.hash(password);

        assertNotEquals(password, hash);
        assertTrue(hash.matches("^\\$2[aby]\\$10\\$.+"));
        assertTrue(new BCryptPasswordEncoder(10).matches(password, hash));
    }

    @Test
    void rejectsTooShortOrTooManyUtf8Bytes() {
        assertThrows(IllegalArgumentException.class, () -> hasher.hash("short"));
        assertThrows(IllegalArgumentException.class, () -> hasher.hash("中".repeat(25)));
    }
}