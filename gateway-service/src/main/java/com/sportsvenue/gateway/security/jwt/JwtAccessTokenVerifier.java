package com.sportsvenue.gateway.security.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 网关侧 HS256 JWT 访问令牌验签与声明解析组件。
 */
@Component
public class JwtAccessTokenVerifier {

    private static final String EXPECTED_ALGORITHM = Jwts.SIG.HS256.getId();

    private final SecretKey signingKey;
    private final GatewayJwtProperties properties;
    private final Clock clock;

    public JwtAccessTokenVerifier(
            SecretKey jwtSigningKey,
            GatewayJwtProperties properties,
            Clock applicationClock
    ) {
        this.signingKey = jwtSigningKey;
        this.properties = properties;
        this.clock = applicationClock;
    }

    /**
     * 校验 HS256 签名、签发者、受众及有效期，并解析出结构化声明。
     * 任何签名错误、过期或必要声明缺失均统一抛出 {@link InvalidAccessTokenException}。
     */
    public ParsedAccessToken verify(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidAccessTokenException();
        }

        Jws<Claims> jws;
        try {
            jws = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(properties.getIssuer())
                    .requireAudience(properties.getAudience())
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new InvalidAccessTokenException();
        }

        // 明确校验签名算法为 HS256，防止算法降级或混淆
        if (!EXPECTED_ALGORITHM.equals(jws.getHeader().getAlgorithm())) {
            throw new InvalidAccessTokenException();
        }

        Claims claims = jws.getPayload();
        Long userId = parsePositiveLong(claims.getSubject());
        String sessionId = requireNonBlankString(claims.get("sid"));
        String tokenId = requireNonBlankString(claims.getId());
        Long tokenVersion = parseNonNegativeLong(claims.get("ver"));
        List<String> roles = parseRoles(claims.get("roles"));
        Date expiration = claims.getExpiration();

        if (expiration == null) {
            throw new InvalidAccessTokenException();
        }

        return new ParsedAccessToken(
                userId,
                sessionId,
                tokenId,
                roles,
                tokenVersion,
                expiration.toInstant()
        );
    }

    private Long parsePositiveLong(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new InvalidAccessTokenException();
        }
        try {
            long value = Long.parseLong(rawValue);
            if (value <= 0) {
                throw new InvalidAccessTokenException();
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new InvalidAccessTokenException();
        }
    }

    private Long parseNonNegativeLong(Object rawValue) {
        if (!(rawValue instanceof Number number)) {
            throw new InvalidAccessTokenException();
        }
        long value = number.longValue();
        if (value < 0) {
            throw new InvalidAccessTokenException();
        }
        return value;
    }

    private String requireNonBlankString(Object rawValue) {
        if (!(rawValue instanceof String value) || value.isBlank()) {
            throw new InvalidAccessTokenException();
        }
        return value;
    }

    private List<String> parseRoles(Object rawValue) {
        if (!(rawValue instanceof List<?> rawList)) {
            throw new InvalidAccessTokenException();
        }
        List<String> roles = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (!(item instanceof String role) || role.isBlank()) {
                throw new InvalidAccessTokenException();
            }
            roles.add(role);
        }
        return List.copyOf(roles);
    }
}
