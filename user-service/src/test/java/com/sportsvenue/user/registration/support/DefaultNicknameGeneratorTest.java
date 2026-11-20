package com.sportsvenue.user.registration.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DefaultNicknameGeneratorTest {

    private final DefaultNicknameGenerator generator = new DefaultNicknameGenerator();

    @Test
    void generatesExpectedFormat() {
        for (int i = 0; i < 20; i++) {
            String nickname = generator.generate();

            assertTrue(nickname.matches("用户[0-9a-f]{8}"));
            assertEquals(10, nickname.codePointCount(0, nickname.length()));
        }
    }
}