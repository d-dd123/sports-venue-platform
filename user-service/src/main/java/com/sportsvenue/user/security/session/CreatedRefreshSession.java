package com.sportsvenue.user.security.session;

import com.sportsvenue.user.security.dto.TokenPair;

/**
 * 新建刷新会话的结果快照，包含用于在事务回滚时补偿清理 Redis 键的标识。
 */
public record CreatedRefreshSession(
        String sessionId,
        String refreshTokenHash,
        TokenPair tokenPair
) {
}
