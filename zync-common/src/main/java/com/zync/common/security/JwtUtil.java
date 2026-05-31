package com.zync.common.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

/**
 * Shared JWT utility for all ZYNC services.
 * <p>
 * Auth Service uses this for token generation + validation.
 * Other services use this for token validation only (extractUserId, isValid).
 * <p>
 * All services share the same {@code jwt.secret} so tokens issued by Auth Service
 * can be validated by any downstream service.
 */
@Component
public class JwtUtil {

    private final SecretKey key;
    private final long accessTokenExpiry;

    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.access-token-expiry:3600}") long accessTokenExpiry) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenExpiry = accessTokenExpiry;
    }

    /** Generate an access token (used only by Auth Service). */
    public String generateAccessToken(String userId, String username, String tier) {
        return Jwts.builder()
                .subject(userId)
                .claims(Map.of("username", username, "tier", tier))
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(accessTokenExpiry)))
                .signWith(key)
                .compact();
    }

    /** Parse and validate a token. Throws JwtException if invalid/expired. */
    public Claims parseToken(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    /**
     * Extract user ID from a "Bearer xxx" authorization header.
     * Returns null if the header is missing, malformed, or the token is invalid.
     */
    public String extractUserId(String bearerToken) {
        if (bearerToken == null || !bearerToken.startsWith("Bearer ")) {
            return null;
        }
        try {
            Claims claims = parseToken(bearerToken.substring(7));
            return claims.getSubject();
        } catch (JwtException e) {
            return null;
        }
    }

    /** Check whether a raw token string is valid. */
    public boolean isValid(String token) {
        try {
            parseToken(token);
            return true;
        } catch (JwtException e) {
            return false;
        }
    }
}

