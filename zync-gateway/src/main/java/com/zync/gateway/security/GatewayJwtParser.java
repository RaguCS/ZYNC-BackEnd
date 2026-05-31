package com.zync.gateway.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

/**
 * Gateway-local JWT parser. Validates tokens using the shared secret.
 * Does NOT generate tokens — that's Auth Service's job.
 *
 * Returns parsed claims so the gateway can inject X-User-ID, X-User-Role,
 * X-Device-ID headers into downstream requests.
 */
@Component
public class GatewayJwtParser {

    @Value("${jwt.secret}")
    private String secret;

    private SecretKey key;

    @PostConstruct
    void init() {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Parse and validate a JWT token.
     *
     * @param token raw JWT string (without "Bearer " prefix)
     * @return parsed claims
     * @throws JwtException if token is invalid, expired, or tampered
     */
    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Try to parse a token, returning null on failure instead of throwing.
     */
    public Claims tryParse(String token) {
        try {
            return parse(token);
        } catch (JwtException e) {
            return null;
        }
    }
}

