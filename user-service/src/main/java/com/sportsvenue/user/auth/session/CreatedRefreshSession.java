package com.sportsvenue.user.auth.session;

import com.sportsvenue.user.auth.dto.TokenPair;

public record CreatedRefreshSession(
        Long userId,
        String sessionId,
        String refreshTokenHash,
        TokenPair tokenPair
) {
}