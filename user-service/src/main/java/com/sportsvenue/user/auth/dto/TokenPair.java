package com.sportsvenue.user.auth.dto;

public record TokenPair(
        String tokenType,
        String accessToken,
        long accessTokenExpiresIn,
        String refreshToken,
        long refreshTokenExpiresIn
) {
}