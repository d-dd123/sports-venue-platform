package com.sportsvenue.user.auth.jwt;

import java.time.Instant;

public record IssuedAccessToken(
        String value,
        String tokenId,
        Instant expiresAt
) {
}