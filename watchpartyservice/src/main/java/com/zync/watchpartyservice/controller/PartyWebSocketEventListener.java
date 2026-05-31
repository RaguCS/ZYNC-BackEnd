package com.zync.watchpartyservice.controller;

import com.zync.watchpartyservice.service.PartyService;
import com.zync.watchpartyservice.service.PartySessionRegistry;
import com.zync.watchpartyservice.service.PartySessionRegistry.SessionInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Slf4j
@Component
@RequiredArgsConstructor
public class PartyWebSocketEventListener {

    private final PartySessionRegistry sessionRegistry;
    private final PartyService         partyService;

    /**
     * When a WebSocket client drops (tab closed, network lost, etc.),
     * auto-remove them from their party — same effect as calling /leave.
     * Host auto-reassign and party-end logic is handled inside leaveParty().
     */
    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        String sessionId = event.getSessionId();
        SessionInfo info = sessionRegistry.get(sessionId);
        if (info == null) return;

        sessionRegistry.remove(sessionId);
        log.info("WebSocket disconnect: sessionId={} user={} party={} — auto-leaving",
            sessionId, info.userId(), info.partyId());
        try {
            partyService.leaveParty(info.partyId(), info.userId());
        } catch (Exception e) {
            log.warn("Auto-leave failed for user={} party={}: {}", info.userId(), info.partyId(), e.getMessage());
        }
    }
}
