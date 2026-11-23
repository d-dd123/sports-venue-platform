package com.sportsvenue.user.security.session;

import com.sportsvenue.user.security.dto.TokenPair;

public record CreatedRefreshSession(
        Long userId,
        String sessionId,
        String refreshTokenHash,
        TokenPair tokenPair
) {
}