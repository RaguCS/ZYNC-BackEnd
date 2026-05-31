package com.zync.watchpartyservice.service;

import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.watchpartyservice.dto.response.SyncEvent;
import com.zync.watchpartyservice.model.entity.WatchParty;
import com.zync.watchpartyservice.model.enums.PartyStatus;
import com.zync.watchpartyservice.model.enums.SyncEventType;
import com.zync.watchpartyservice.repository.PartyMemberRepository;
import com.zync.watchpartyservice.repository.WatchPartyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class PartySyncService {

    private static final String PARTY_TOPIC = "/topic/party/";
    private static final String USER_QUEUE  = "/queue/party";

    private final WatchPartyRepository  partyRepository;
    private final PartyMemberRepository memberRepository;
    private final PartyStateService     partyStateService;
    private final SimpMessagingTemplate messagingTemplate;
    private final AsyncTaskExecutor     taskExecutor;

    public PartySyncService(WatchPartyRepository partyRepository,
                            PartyMemberRepository memberRepository,
                            PartyStateService partyStateService,
                            SimpMessagingTemplate messagingTemplate,
                            @Qualifier("applicationTaskExecutor") AsyncTaskExecutor taskExecutor) {
        this.partyRepository  = partyRepository;
        this.memberRepository = memberRepository;
        this.partyStateService = partyStateService;
        this.messagingTemplate = messagingTemplate;
        this.taskExecutor     = taskExecutor;
    }

    // ── PLAY ─────────────────────────────────────────────────────────────────
    // Validates synchronously; countdown + broadcast run on async executor to
    // avoid blocking the STOMP message broker thread.

    public void handlePlay(String partyId, String userId, long positionSecs) {
        WatchParty party = requireActiveParty(partyId);
        requireHost(party, userId);
        requireActiveMember(partyId, userId);

        taskExecutor.execute(() -> runCountdownAndPlay(partyId, userId, positionSecs));
    }

    private void runCountdownAndPlay(String partyId, String userId, long positionSecs) {
        for (int count = 3; count >= 1; count--) {
            broadcastToParty(partyId, SyncEvent.builder()
                .eventType(SyncEventType.COUNTDOWN)
                .partyId(partyId)
                .triggeredBy(userId)
                .positionSecs(positionSecs)
                .serverTimeMs(System.currentTimeMillis())
                .status(PartyStatus.WAITING.name())
                .extraData(String.valueOf(count))
                .build());
            try { Thread.sleep(1000); } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }

        boolean locked = partyStateService.acquireLock(partyId);
        try {
            partyStateService.updatePlaybackState(partyId, PartyStatus.PLAYING, positionSecs);
            partyRepository.updatePosition(partyId, positionSecs);
        } finally {
            if (locked) partyStateService.releaseLock(partyId);
        }

        broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.PLAY)
            .partyId(partyId)
            .triggeredBy(userId)
            .positionSecs(positionSecs)
            .serverTimeMs(System.currentTimeMillis())
            .status(PartyStatus.PLAYING.name())
            .build());

        log.info("PLAY broadcast: party={} position={}s triggeredBy={}", partyId, positionSecs, userId);
    }

    // ── PAUSE ─────────────────────────────────────────────────────────────────

    public void handlePause(String partyId, String userId, long positionSecs) {
        WatchParty party = requireActiveParty(partyId);
        requireHost(party, userId);
        requireActiveMember(partyId, userId);

        boolean locked = partyStateService.acquireLock(partyId);
        try {
            partyStateService.updatePlaybackState(partyId, PartyStatus.PAUSED, positionSecs);
            partyRepository.updatePosition(partyId, positionSecs);
        } finally {
            if (locked) partyStateService.releaseLock(partyId);
        }

        broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.PAUSE)
            .partyId(partyId)
            .triggeredBy(userId)
            .positionSecs(positionSecs)
            .serverTimeMs(System.currentTimeMillis())
            .status(PartyStatus.PAUSED.name())
            .build());

        log.info("PAUSE broadcast: party={} position={}s triggeredBy={}", partyId, positionSecs, userId);
    }

    // ── SEEK ──────────────────────────────────────────────────────────────────

    public void handleSeek(String partyId, String userId, long positionSecs) {
        WatchParty party = requireActiveParty(partyId);
        requireHost(party, userId);
        requireActiveMember(partyId, userId);

        String currentStatus = partyStateService.getPartyState(partyId)
            .getOrDefault("status", party.getStatus().name());

        boolean locked = partyStateService.acquireLock(partyId);
        try {
            partyStateService.updatePlaybackState(
                partyId, PartyStatus.valueOf(currentStatus), positionSecs);
            partyRepository.updatePosition(partyId, positionSecs);
        } finally {
            if (locked) partyStateService.releaseLock(partyId);
        }

        broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.SEEK)
            .partyId(partyId)
            .triggeredBy(userId)
            .positionSecs(positionSecs)
            .serverTimeMs(System.currentTimeMillis())
            .status(currentStatus)
            .build());

        log.info("SEEK broadcast: party={} position={}s triggeredBy={}", partyId, positionSecs, userId);
    }

    // ── Sync state for late joiners ────────────────────────────────────────────

    public void broadcastSyncState(String partyId) {
        WatchParty party = partyRepository.findById(partyId).orElse(null);
        if (party == null) return;

        var state = partyStateService.getPartyState(partyId);
        long position = party.getCurrentPositionSecs();
        String status = party.getStatus().name();
        if (state.containsKey("positionSecs")) {
            try { position = Long.parseLong(state.get("positionSecs")); } catch (NumberFormatException ignored) {}
        }
        if (state.containsKey("status")) status = state.get("status");

        broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.SYNC_STATE)
            .partyId(partyId)
            .positionSecs(position)
            .serverTimeMs(System.currentTimeMillis())
            .status(status)
            .build());
    }

    // ── Broadcast helpers ─────────────────────────────────────────────────────

    public void broadcastToParty(String partyId, SyncEvent event) {
        messagingTemplate.convertAndSend(PARTY_TOPIC + partyId, event);
    }

    public void sendToUser(String userId, SyncEvent event) {
        messagingTemplate.convertAndSendToUser(userId, USER_QUEUE, event);
    }

    // ── Guards ────────────────────────────────────────────────────────────────

    private WatchParty requireActiveParty(String partyId) {
        return partyRepository.findByPartyIdAndStatusNot(partyId, PartyStatus.ENDED)
            .orElseThrow(() -> new ApiException(ErrorCode.PARTY_NOT_FOUND));
    }

    private void requireHost(WatchParty party, String userId) {
        if (!party.getHostUserId().equals(userId)) {
            throw new ApiException(ErrorCode.NOT_HOST);
        }
    }

    private void requireActiveMember(String partyId, String userId) {
        if (!memberRepository.existsByPartyIdAndUserIdAndActiveTrue(partyId, userId)) {
            throw new ApiException(ErrorCode.NOT_A_MEMBER);
        }
    }
}
