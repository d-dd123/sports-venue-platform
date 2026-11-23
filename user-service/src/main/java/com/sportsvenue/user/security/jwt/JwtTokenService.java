package com.sportsvenue.user.security.jwt;

import com.sportsvenue.user.security.jwt.JwtProperties;
import io.jsonwebtoken.Jwts;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;


@Component
public class JwtTokenService {

    private final SecretKey signingKey;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtTokenService(
            SecretKey jwtSigningKey,
            JwtProperties properties,
            Clock applicationClock
    ) {
        this.signingKey = jwtSigningKey;
        this.properties = properties;
        this.clock = applicationClock;
    }

    public IssuedAccessToken issue(
            Long userId,
            Long tokenVersion,
            List<String> roles,
            String sessionId
    ) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(properties.getAccessTtl());
        String tokenId = UUID.randomUUID().toString();

        String token = Jwts.builder()
                .issuer(properties.getIssuer())
                .subject(userId.toString())
                .audience()
                    .add(properties.getAudience())
                    .and()
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .id(tokenId)
                .claim("sid", sessionId)
                .claim("roles", roles)
                .claim("ver", tokenVersion)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();

        return new IssuedAccessToken(token, tokenId, expiresAt);
    }
}