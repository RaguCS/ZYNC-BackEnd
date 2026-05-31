package com.zync.watchpartyservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory map of STOMP sessionId → (userId, partyId).
 * Used by the disconnect listener to auto-leave parties when a WebSocket drops.
 */
@Slf4j
@Component
public class PartySessionRegistry {

    private final ConcurrentHashMap<String, SessionInfo> sessions = new ConcurrentHashMap<>();

    public void register(String sessionId, String userId, String partyId) {
        sessions.put(sessionId, new SessionInfo(userId, partyId));
        log.debug("Session registered: sessionId={} user={} party={}", sessionId, userId, partyId);
    }

    public SessionInfo get(String sessionId) {
        return sessions.get(sessionId);
    }

    public void remove(String sessionId) {
        sessions.remove(sessionId);
    }

    public int size() {
        return sessions.size();
    }

    public long activePartyCount() {
        return sessions.values().stream()
            .map(SessionInfo::partyId)
            .distinct()
            .count();
    }

    public record SessionInfo(String userId, String partyId) {}
}
