package com.zync.watchpartyservice.service;

import com.zync.watchpartyservice.dto.response.SyncEvent;
import com.zync.watchpartyservice.kafka.PartyEventPublisher;
import com.zync.watchpartyservice.model.entity.WatchParty;
import com.zync.watchpartyservice.model.enums.PartyStatus;
import com.zync.watchpartyservice.model.enums.SyncEventType;
import com.zync.watchpartyservice.repository.PartyMemberRepository;
import com.zync.watchpartyservice.repository.WatchPartyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Polls every 5 minutes for parties whose expires_at has passed.
 * Marks them ENDED, cleans up Redis state, notifies connected members,
 * and fires a PARTY_ENDED Kafka event for downstream consumers.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PartyExpirationScheduler {

    private final WatchPartyRepository  partyRepository;
    private final PartyMemberRepository memberRepository;
    private final PartyStateService     partyStateService;
    private final PartySyncService      syncService;
    private final PartyEventPublisher   eventPublisher;

    @Scheduled(fixedDelayString = "${party.expiration-check-interval-ms:300000}")
    @Transactional
    public void expireStaleParties() {
        Instant now = Instant.now();
        List<WatchParty> expired = partyRepository
            .findByStatusNotAndExpiresAtBefore(PartyStatus.ENDED, now);

        if (expired.isEmpty()) return;

        log.info("Expiration sweep: found {} stale parties", expired.size());

        for (WatchParty party : expired) {
            try {
                expireOne(party, now);
            } catch (Exception e) {
                log.error("Failed to expire party {}: {}", party.getPartyId(), e.getMessage());
            }
        }
    }

    private void expireOne(WatchParty party, Instant now) {
        String partyId = party.getPartyId();

        partyRepository.endParty(partyId, PartyStatus.ENDED, now);
        memberRepository.deactivateAllMembers(partyId, now);
        partyStateService.deletePartyState(partyId);

        syncService.broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.PARTY_ENDED)
            .partyId(partyId)
            .serverTimeMs(System.currentTimeMillis())
            .status(PartyStatus.ENDED.name())
            .build());

        eventPublisher.publishPartyEnded(partyId, party.getHostUserId(), party.getMovieId());

        log.info("Expired party {} (host={} movie={} expiredAt={})",
            partyId, party.getHostUserId(), party.getMovieId(), party.getExpiresAt());
    }
}
