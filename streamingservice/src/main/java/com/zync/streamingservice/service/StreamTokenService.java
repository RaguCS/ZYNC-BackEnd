package com.zync.streamingservice.service;

import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.proto.movie.DashManifestResponse;
import com.zync.streamingservice.dto.response.StreamTokenResponse;
import com.zync.streamingservice.grpc.MovieServiceGrpcClient;
import com.zync.streamingservice.kafka.StreamEventPublisher;
import com.zync.streamingservice.model.entity.StreamToken;
import com.zync.streamingservice.repository.StreamTokenRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class StreamTokenService {

    private static final String TOKEN_KEY_PREFIX  = "stream:token:";
    private static final String ACTIVE_KEY_PREFIX = "stream:active:";

    private final StreamTokenRepository tokenRepository;
    private final StringRedisTemplate redisTemplate;
    private final MovieServiceGrpcClient movieServiceClient;
    private final StreamEventPublisher streamEventPublisher;
    private final MeterRegistry meterRegistry;

    @Value("${streaming.token.ttl-seconds:14400}")
    private long tokenTtlSeconds;

    @Value("${streaming.manifest.base-url:http://localhost/dash}")
    private String manifestBaseUrl;

    @Transactional
    public StreamTokenResponse issueToken(String userId, String movieId, String tier, String partyId) {
        DashManifestResponse dash = movieServiceClient.getDashManifest(movieId);

        if (dash != null) {
            if (!"ACTIVE".equals(dash.getStatus())) {
                throw new ApiException(ErrorCode.MOVIE_NOT_FOUND,
                    "Movie is not available for streaming: " + movieId);
            }
            if (dash.getIsPremium() && !"PREMIUM".equalsIgnoreCase(tier)) {
                throw new ApiException(ErrorCode.PREMIUM_REQUIRED);
            }
        } else {
            log.warn("Movie Service unavailable — issuing token without validation for movie={}", movieId);
        }

        String tokenId    = "stk_" + UUID.randomUUID().toString().replace("-", "");
        Instant now       = Instant.now();
        Instant expiresAt = now.plusSeconds(tokenTtlSeconds);
        String manifestUrl = buildManifestUrl(movieId, dash);

        storeInRedis(tokenId, userId, movieId, partyId, tier, now, expiresAt);

        tokenRepository.save(StreamToken.builder()
            .tokenId(tokenId)
            .userId(userId)
            .movieId(movieId)
            .partyId(partyId)
            .tier(tier)
            .expiresAt(expiresAt)
            .createdAt(now)
            .build());

        log.info("Issued stream token {} for user={} movie={} tier={}", tokenId, userId, movieId, tier);
        Counter.builder("streaming.tokens.issued")
            .tag("tier", tier != null ? tier.toUpperCase() : "FREE")
            .description("Number of stream tokens issued by subscription tier")
            .register(meterRegistry)
            .increment();
        streamEventPublisher.publishStreamStarted(userId, movieId, tokenId, tier, partyId);

        return StreamTokenResponse.builder()
            .streamToken(tokenId)
            .manifestUrl(manifestUrl)
            .expiresIn((int) tokenTtlSeconds)
            .userId(userId)
            .movieId(movieId)
            .tier(tier)
            .build();
    }

    public Map<String, String> validateToken(String tokenId) {
        try {
            HashOperations<String, Object, Object> hashOps = redisTemplate.opsForHash();
            Map<Object, Object> raw = hashOps.entries(TOKEN_KEY_PREFIX + tokenId);
            if (!raw.isEmpty()) {
                Map<String, String> result = new HashMap<>();
                raw.forEach((k, v) -> result.put(k.toString(), v.toString()));
                return result;
            }
        } catch (Exception e) {
            log.warn("Redis unavailable during token validation, falling back to DB: {}", e.getMessage());
            return validateFromDb(tokenId);
        }
        return Map.of();
    }

    @Transactional
    public boolean revokeToken(String tokenId) {
        tokenRepository.findByTokenIdAndRevokedFalse(tokenId).ifPresent(t ->
            streamEventPublisher.publishStreamStopped(t.getUserId(), t.getMovieId(), tokenId));

        try {
            redisTemplate.delete(TOKEN_KEY_PREFIX + tokenId);
        } catch (Exception e) {
            log.warn("Redis delete failed for token {}: {}", tokenId, e.getMessage());
        }
        return tokenRepository.revokeToken(tokenId) > 0;
    }

    private String buildManifestUrl(String movieId, DashManifestResponse dash) {
        if (dash != null && !dash.getManifestPath().isBlank()) {
            return dash.getManifestPath();
        }
        return manifestBaseUrl + "/" + movieId + "/manifest.mpd";
    }

    private void storeInRedis(String tokenId, String userId, String movieId,
                              String partyId, String tier, Instant issuedAt, Instant expiresAt) {
        try {
            String key = TOKEN_KEY_PREFIX + tokenId;
            Map<String, String> data = new HashMap<>();
            data.put("userId",    userId);
            data.put("movieId",   movieId);
            data.put("partyId",   partyId != null ? partyId : "");
            data.put("tier",      tier);
            data.put("issuedAt",  String.valueOf(issuedAt.getEpochSecond()));
            data.put("expiresAt", String.valueOf(expiresAt.getEpochSecond()));

            redisTemplate.opsForHash().putAll(key, data);
            redisTemplate.expire(key, tokenTtlSeconds, TimeUnit.SECONDS);

            String activeKey = ACTIVE_KEY_PREFIX + userId;
            redisTemplate.opsForSet().add(activeKey, movieId);
            redisTemplate.expire(activeKey, tokenTtlSeconds, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Redis write failed for token {}, issued DB-only: {}", tokenId, e.getMessage());
        }
    }

    private Map<String, String> validateFromDb(String tokenId) {
        return tokenRepository.findByTokenIdAndRevokedFalse(tokenId)
            .filter(t -> t.getExpiresAt().isAfter(Instant.now()))
            .map(t -> {
                Map<String, String> m = new HashMap<>();
                m.put("userId",  t.getUserId());
                m.put("movieId", t.getMovieId());
                m.put("partyId", t.getPartyId() != null ? t.getPartyId() : "");
                m.put("tier",    t.getTier());
                return m;
            })
            .orElse(Map.of());
    }
}
