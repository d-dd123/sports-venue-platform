package com.sportsvenue.user.registration.dto;

import com.sportsvenue.user.auth.dto.TokenPair;

public record RegistrationAuthResult(
        RegisteredUser user,
        TokenPair tokens
) {
}