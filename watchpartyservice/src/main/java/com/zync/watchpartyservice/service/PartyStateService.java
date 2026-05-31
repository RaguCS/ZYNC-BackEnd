package com.zync.watchpartyservice.service;

import com.zync.watchpartyservice.model.enums.PartyStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static com.zync.watchpartyservice.service.PartyRedisKeys.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class PartyStateService {

    private static final Duration LOCK_TTL  = Duration.ofMillis(500);

    private final StringRedisTemplate redis;

    @Value("${party.ttl-hours:6}")
    private long partyTtlHours;

    // ── Initialise state on party creation ───────────────────────────────────

    public void initPartyState(String partyId, String movieId, String hostUserId) {
        Duration ttl = Duration.ofHours(partyTtlHours);
        try {
            HashOperations<String, String, String> hash = redis.opsForHash();
            String stateKey = state(partyId);
            hash.putAll(stateKey, Map.of(
                F_STATUS,      PartyStatus.WAITING.name(),
                F_MOVIE_ID,    movieId,
                F_HOST,        hostUserId,
                F_POSITION,    "0",
                F_SERVER_TIME, String.valueOf(Instant.now().getEpochSecond())
            ));
            redis.expire(stateKey, ttl);
            redis.expire(members(partyId), ttl);
        } catch (Exception e) {
            log.warn("Redis unavailable — party {} created DB-only: {}", partyId, e.getMessage());
        }
    }

    // ── State reads ───────────────────────────────────────────────────────────

    public Map<String, String> getPartyState(String partyId) {
        try {
            HashOperations<String, String, String> hash = redis.opsForHash();
            Map<String, String> result = hash.entries(state(partyId));
            return result.isEmpty() ? Map.of() : result;
        } catch (Exception e) {
            log.warn("Redis unavailable reading party {} state: {}", partyId, e.getMessage());
            return Map.of();
        }
    }

    public Set<String> getActiveMembers(String partyId) {
        try {
            Set<String> members = redis.opsForSet().members(members(partyId));
            return members != null ? members : Set.of();
        } catch (Exception e) {
            log.warn("Redis unavailable reading party {} members: {}", partyId, e.getMessage());
            return Set.of();
        }
    }

    public int getActiveMemberCount(String partyId) {
        try {
            Long size = redis.opsForSet().size(members(partyId));
            return size != null ? size.intValue() : 0;
        } catch (Exception e) {
            log.warn("Redis unavailable counting party {} members: {}", partyId, e.getMessage());
            return 0;
        }
    }

    // ── Playback state mutation ───────────────────────────────────────────────

    public void updatePlaybackState(String partyId, PartyStatus status, long positionSecs) {
        try {
            HashOperations<String, String, String> hash = redis.opsForHash();
            hash.putAll(state(partyId), Map.of(
                F_STATUS,      status.name(),
                F_POSITION,    String.valueOf(positionSecs),
                F_SERVER_TIME, String.valueOf(Instant.now().getEpochSecond())
            ));
        } catch (Exception e) {
            log.warn("Redis unavailable updating playback for party {}: {}", partyId, e.getMessage());
        }
    }

    public void updateHost(String partyId, String newHostUserId) {
        try {
            redis.opsForHash().put(state(partyId), F_HOST, newHostUserId);
        } catch (Exception e) {
            log.warn("Redis unavailable updating host for party {}: {}", partyId, e.getMessage());
        }
    }

    // ── Member management ─────────────────────────────────────────────────────

    public void addMember(String partyId, String userId) {
        try {
            redis.opsForSet().add(members(partyId), userId);
        } catch (Exception e) {
            log.warn("Redis unavailable adding member {} to party {}: {}", userId, partyId, e.getMessage());
        }
    }

    public void removeMember(String partyId, String userId) {
        try {
            redis.opsForSet().remove(members(partyId), userId);
        } catch (Exception e) {
            log.warn("Redis unavailable removing member {} from party {}: {}", userId, partyId, e.getMessage());
        }
    }

    // ── Cleanup ───────────────────────────────────────────────────────────────

    public void deletePartyState(String partyId) {
        try {
            redis.delete(state(partyId));
            redis.delete(members(partyId));
            redis.delete(lock(partyId));
        } catch (Exception e) {
            log.warn("Redis unavailable deleting state for party {}: {}", partyId, e.getMessage());
        }
    }

    // ── Distributed lock (SETNX) ─────────────────────────────────────────────
    // Used for synchronized host operations (PLAY/PAUSE/SEEK) to prevent
    // race conditions when multiple clients issue commands simultaneously.

    public boolean acquireLock(String partyId) {
        try {
            Boolean acquired = redis.opsForValue()
                .setIfAbsent(lock(partyId), "1", LOCK_TTL);
            return Boolean.TRUE.equals(acquired);
        } catch (Exception e) {
            log.warn("Redis unavailable acquiring lock for party {}, proceeding unlocked: {}", partyId, e.getMessage());
            return true;
        }
    }

    public void releaseLock(String partyId) {
        try {
            redis.delete(lock(partyId));
        } catch (Exception e) {
            log.warn("Redis unavailable releasing lock for party {}: {}", partyId, e.getMessage());
        }
    }
}
