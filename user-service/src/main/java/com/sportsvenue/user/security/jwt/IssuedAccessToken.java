package com.sportsvenue.user.security.jwt;

import java.time.Instant;

public record IssuedAccessToken(
        String value,
        String tokenId,
        Instant expiresAt
) {
}