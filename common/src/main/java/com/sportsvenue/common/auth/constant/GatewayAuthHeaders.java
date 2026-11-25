package com.sportsvenue.common.auth.constant;

import java.util.List;

/**
 * 网关与下游业务服务之间透传认证上下文的标准内部请求头常量。
 * 网关在认证前必须先剥离客户端携带的此类请求头，防止外部伪造身份。
 */
public final class GatewayAuthHeaders {

    public static final String GATEWAY_KEY = "X-Gateway-Key";
    public static final String USER_ID = "X-User-Id";
    public static final String USER_SESSION_ID = "X-User-Session-Id";
    public static final String USER_TOKEN_ID = "X-User-Token-Id";
    public static final String USER_ROLES = "X-User-Roles";
    public static final String USER_TOKEN_VERSION = "X-User-Token-Version";
    public static final String USER_EXPIRES_AT = "X-User-Expires-At";

    public static final List<String> ALL_TRUSTED_HEADERS = List.of(
            GATEWAY_KEY,
            USER_ID,
            USER_SESSION_ID,
            USER_TOKEN_ID,
            USER_ROLES,
            USER_TOKEN_VERSION,
            USER_EXPIRES_AT
    );

    private GatewayAuthHeaders() {
    }
}
