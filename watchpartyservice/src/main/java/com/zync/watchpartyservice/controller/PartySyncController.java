package com.zync.watchpartyservice.controller;

import com.zync.watchpartyservice.dto.request.SyncCommand;
import com.zync.watchpartyservice.service.PartySessionRegistry;
import com.zync.watchpartyservice.service.PartySyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

/**
 * STOMP message handlers — clients connect to /ws/party (SockJS).
 *
 * Client → Server destinations (prefixed with /app by broker config):
 *   /app/party/{partyId}/connect  → register session (must be sent after STOMP CONNECT)
 *   /app/party/{partyId}/play     → handlePlay   (host only)
 *   /app/party/{partyId}/pause    → handlePause  (host only)
 *   /app/party/{partyId}/seek     → handleSeek   (host only)
 *
 * Server → Client broadcasts:
 *   /topic/party/{partyId}        → all room members (SyncEvent)
 *   /user/{userId}/queue/party    → per-user (KICKED, PARTY_ENDED, etc.)
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class PartySyncController {

    private final PartySyncService     syncService;
    private final PartySessionRegistry sessionRegistry;

    /**
     * Client registers its session after REST join.
     * Required for disconnect-based auto-leave to work.
     * Send immediately after STOMP CONNECT:
     *   SEND /app/party/{partyId}/connect  body: {"userId":"...", "positionSecs":0}
     */
    @MessageMapping("/party/{partyId}/connect")
    public void connect(@DestinationVariable String partyId,
                        SyncCommand command,
                        SimpMessageHeaderAccessor headerAccessor) {
        String sessionId = headerAccessor.getSessionId();
        if (sessionId != null && command.getUserId() != null) {
            sessionRegistry.register(sessionId, command.getUserId(), partyId);
            log.debug("STOMP CONNECT registered: party={} user={} session={}", partyId, command.getUserId(), sessionId);
        }
    }

    @MessageMapping("/party/{partyId}/play")
    public void play(@DestinationVariable String partyId, SyncCommand command) {
        log.debug("STOMP PLAY: party={} user={} pos={}", partyId, command.getUserId(), command.getPositionSecs());
        syncService.handlePlay(partyId, command.getUserId(), command.getPositionSecs());
    }

    @MessageMapping("/party/{partyId}/pause")
    public void pause(@DestinationVariable String partyId, SyncCommand command) {
        log.debug("STOMP PAUSE: party={} user={} pos={}", partyId, command.getUserId(), command.getPositionSecs());
        syncService.handlePause(partyId, command.getUserId(), command.getPositionSecs());
    }

    @MessageMapping("/party/{partyId}/seek")
    public void seek(@DestinationVariable String partyId, SyncCommand command) {
        log.debug("STOMP SEEK: party={} user={} pos={}", partyId, command.getUserId(), command.getPositionSecs());
        syncService.handleSeek(partyId, command.getUserId(), command.getPositionSecs());
    }
}
