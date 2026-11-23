package com.sportsvenue.user.account.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserProfileTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void serializesUserIdAsDecimalString() throws Exception {
        UserProfile profile = new UserProfile(
                9007199254740993L, "13800000000", "用户abcdef12", "ACTIVE", List.of("USER"));

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(profile));

        assertTrue(json.get("userId").isTextual());
        assertEquals("9007199254740993", json.get("userId").asText());
    }
}
