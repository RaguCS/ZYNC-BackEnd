package com.zync.watchpartyservice.service;

import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.watchpartyservice.dto.request.CreatePartyRequest;
import com.zync.watchpartyservice.dto.response.MemberResponse;
import com.zync.watchpartyservice.dto.response.PartyResponse;
import com.zync.watchpartyservice.dto.response.PartyStreamTokenResponse;
import com.zync.watchpartyservice.dto.response.SyncEvent;
import com.zync.watchpartyservice.grpc.StreamingServiceGrpcClient;
import com.zync.watchpartyservice.grpc.UserServiceGrpcClient;
import com.zync.watchpartyservice.kafka.PartyEventPublisher;
import com.zync.watchpartyservice.model.entity.PartyMember;
import com.zync.watchpartyservice.model.entity.WatchParty;
import com.zync.watchpartyservice.model.enums.PartyStatus;
import com.zync.watchpartyservice.model.enums.SyncEventType;
import com.zync.watchpartyservice.repository.PartyMemberRepository;
import com.zync.watchpartyservice.repository.WatchPartyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PartyService {

    private final WatchPartyRepository     partyRepository;
    private final PartyMemberRepository    memberRepository;
    private final PartyStateService        partyStateService;
    private final StreamingServiceGrpcClient streamingClient;
    private final UserServiceGrpcClient    userServiceClient;
    private final PartySyncService         syncService;
    private final PartyEventPublisher      eventPublisher;

    @Value("${party.default-max-members:10}")
    private int defaultMaxMembers;

    @Value("${party.ttl-hours:6}")
    private long partyTtlHours;

    // ── Create ────────────────────────────────────────────────────────────────

    @Transactional
    public PartyResponse createParty(String hostUserId, CreatePartyRequest request) {
        String partyId   = "prt_" + UUID.randomUUID().toString().replace("-", "");
        int maxMembers   = request.getMaxMembers() != null ? request.getMaxMembers() : defaultMaxMembers;
        Instant now      = Instant.now();

        WatchParty party = WatchParty.builder()
            .partyId(partyId)
            .movieId(request.getMovieId())
            .hostUserId(hostUserId)
            .status(PartyStatus.WAITING)
            .maxMembers(maxMembers)
            .currentPositionSecs(0L)
            .createdAt(now)
            .expiresAt(now.plusSeconds(partyTtlHours * 3600))
            .build();
        partyRepository.save(party);

        PartyMember host = PartyMember.builder()
            .partyId(partyId)
            .userId(hostUserId)
            .joinedAt(now)
            .active(true)
            .build();
        memberRepository.save(host);

        partyStateService.initPartyState(partyId, request.getMovieId(), hostUserId);
        partyStateService.addMember(partyId, hostUserId);

        eventPublisher.publishPartyStarted(partyId, hostUserId, request.getMovieId());
        if (request.getInvitedUserIds() != null && !request.getInvitedUserIds().isEmpty()) {
            eventPublisher.publishInvitesSent(partyId, hostUserId, request.getMovieId(),
                request.getInvitedUserIds());
        }

        log.info("Party {} created by host={} movie={}", partyId, hostUserId, request.getMovieId());
        return buildResponse(party, List.of(host));
    }

    // ── Join ──────────────────────────────────────────────────────────────────

    @Transactional
    public PartyResponse joinParty(String partyId, String userId) {
        WatchParty party = requireActiveParty(partyId);

        if (memberRepository.existsByPartyIdAndUserIdAndActiveTrue(partyId, userId)) {
            throw new ApiException(ErrorCode.ALREADY_IN_PARTY);
        }
        if (memberRepository.countByPartyIdAndActiveTrue(partyId) >= party.getMaxMembers()) {
            throw new ApiException(ErrorCode.PARTY_FULL);
        }
        if (!userServiceClient.validateMembers(List.of(userId))) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "User account is not active");
        }

        PartyMember member = memberRepository
            .findByPartyIdAndUserIdAndActiveTrue(partyId, userId)
            .orElseGet(() -> PartyMember.builder()
                .partyId(partyId)
                .userId(userId)
                .joinedAt(Instant.now())
                .active(true)
                .build());

        member.setActive(true);
        member.setJoinedAt(Instant.now());
        member.setLeftAt(null);
        memberRepository.save(member);
        partyStateService.addMember(partyId, userId);

        // Notify the room that someone joined
        syncService.broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.MEMBER_JOINED)
            .partyId(partyId)
            .triggeredBy(userId)
            .serverTimeMs(System.currentTimeMillis())
            .status(party.getStatus().name())
            .build());

        // Give the new member the current playback state
        syncService.broadcastSyncState(partyId);

        log.info("User {} joined party {}", userId, partyId);
        return buildResponse(party, memberRepository.findByPartyIdAndActiveTrue(partyId));
    }

    // ── Leave ─────────────────────────────────────────────────────────────────

    @Transactional
    public void leaveParty(String partyId, String userId) {
        requireActiveParty(partyId);
        Instant now = Instant.now();

        int updated = memberRepository.deactivateMember(partyId, userId, now);
        if (updated == 0) {
            throw new ApiException(ErrorCode.NOT_A_MEMBER);
        }
        partyStateService.removeMember(partyId, userId);

        List<PartyMember> remaining = memberRepository.findByPartyIdAndActiveTrue(partyId);
        if (remaining.isEmpty()) {
            endPartyInternal(partyId, now);
            syncService.broadcastToParty(partyId, SyncEvent.builder()
                .eventType(SyncEventType.PARTY_ENDED)
                .partyId(partyId)
                .triggeredBy(userId)
                .serverTimeMs(System.currentTimeMillis())
                .status(PartyStatus.ENDED.name())
                .build());
            return;
        }

        // Notify room that member left
        syncService.broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.MEMBER_LEFT)
            .partyId(partyId)
            .triggeredBy(userId)
            .serverTimeMs(System.currentTimeMillis())
            .build());

        // Auto-reassign host if the leaving user was host
        WatchParty party = partyRepository.findById(partyId).orElseThrow();
        if (party.getHostUserId().equals(userId)) {
            String newHost = remaining.get(0).getUserId();
            partyRepository.transferHost(partyId, newHost);
            partyStateService.updateHost(partyId, newHost);
            syncService.broadcastToParty(partyId, SyncEvent.builder()
                .eventType(SyncEventType.HOST_CHANGED)
                .partyId(partyId)
                .serverTimeMs(System.currentTimeMillis())
                .extraData(newHost)
                .build());
            log.info("Host auto-reassigned: party={} newHost={}", partyId, newHost);
        }

        log.info("User {} left party {}", userId, partyId);
    }

    // ── Get ───────────────────────────────────────────────────────────────────

    public PartyResponse getParty(String partyId) {
        WatchParty party = partyRepository.findById(partyId)
            .orElseThrow(() -> new ApiException(ErrorCode.PARTY_NOT_FOUND));
        List<PartyMember> members = memberRepository.findByPartyIdAndActiveTrue(partyId);

        String livePos = partyStateService.getPartyState(partyId).get("positionSecs");
        if (livePos != null) {
            party.setCurrentPositionSecs(Long.parseLong(livePos));
        }
        return buildResponse(party, members);
    }

    // ── Transfer host ─────────────────────────────────────────────────────────

    @Transactional
    public PartyResponse transferHost(String partyId, String requestingUserId, String newHostUserId) {
        WatchParty party = requireActiveParty(partyId);
        requireHost(party, requestingUserId);

        if (!memberRepository.existsByPartyIdAndUserIdAndActiveTrue(partyId, newHostUserId)) {
            throw new ApiException(ErrorCode.NOT_A_MEMBER);
        }
        partyRepository.transferHost(partyId, newHostUserId);
        partyStateService.updateHost(partyId, newHostUserId);
        party.setHostUserId(newHostUserId);

        syncService.broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.HOST_CHANGED)
            .partyId(partyId)
            .triggeredBy(requestingUserId)
            .serverTimeMs(System.currentTimeMillis())
            .extraData(newHostUserId)
            .build());

        log.info("Host transferred: party={} from={} to={}", partyId, requestingUserId, newHostUserId);
        return buildResponse(party, memberRepository.findByPartyIdAndActiveTrue(partyId));
    }

    // ── Kick member ───────────────────────────────────────────────────────────

    @Transactional
    public void kickMember(String partyId, String requestingUserId, String targetUserId) {
        WatchParty party = requireActiveParty(partyId);
        requireHost(party, requestingUserId);

        if (requestingUserId.equals(targetUserId)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Host cannot kick themselves — use leave instead");
        }
        int updated = memberRepository.deactivateMember(partyId, targetUserId, Instant.now());
        if (updated == 0) {
            throw new ApiException(ErrorCode.NOT_A_MEMBER);
        }
        partyStateService.removeMember(partyId, targetUserId);

        // Targeted KICKED event to the kicked user's private queue
        syncService.sendToUser(targetUserId, SyncEvent.builder()
            .eventType(SyncEventType.KICKED)
            .partyId(partyId)
            .triggeredBy(requestingUserId)
            .serverTimeMs(System.currentTimeMillis())
            .build());

        // Notify the rest of the room
        syncService.broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.MEMBER_LEFT)
            .partyId(partyId)
            .triggeredBy(targetUserId)
            .serverTimeMs(System.currentTimeMillis())
            .extraData("kicked")
            .build());

        log.info("User {} kicked from party {} by host {}", targetUserId, partyId, requestingUserId);
    }

    // ── End party ─────────────────────────────────────────────────────────────

    @Transactional
    public void endParty(String partyId, String requestingUserId) {
        WatchParty party = requireActiveParty(partyId);
        requireHost(party, requestingUserId);
        endPartyInternal(partyId, Instant.now());

        syncService.broadcastToParty(partyId, SyncEvent.builder()
            .eventType(SyncEventType.PARTY_ENDED)
            .partyId(partyId)
            .triggeredBy(requestingUserId)
            .serverTimeMs(System.currentTimeMillis())
            .status(PartyStatus.ENDED.name())
            .build());

        log.info("Party {} ended by host {}", partyId, requestingUserId);
    }

    // ── Stream token ──────────────────────────────────────────────────────────

    public PartyStreamTokenResponse getStreamToken(String partyId, String userId, String tier) {
        WatchParty party = requireActiveParty(partyId);

        if (!memberRepository.existsByPartyIdAndUserIdAndActiveTrue(partyId, userId)) {
            throw new ApiException(ErrorCode.NOT_A_MEMBER);
        }
        PartyStreamTokenResponse token =
            streamingClient.issuePartyToken(userId, party.getMovieId(), partyId, tier);

        if (token == null) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE,
                "Streaming Service not available — retry in a moment");
        }
        return token;
    }

    // ── Internal helpers ──────────────────────────────────────────────────────

    private WatchParty requireActiveParty(String partyId) {
        return partyRepository.findByPartyIdAndStatusNot(partyId, PartyStatus.ENDED)
            .orElseThrow(() -> new ApiException(ErrorCode.PARTY_NOT_FOUND));
    }

    private void requireHost(WatchParty party, String userId) {
        if (!party.getHostUserId().equals(userId)) {
            throw new ApiException(ErrorCode.NOT_HOST);
        }
    }

    private void endPartyInternal(String partyId, Instant now) {
        WatchParty party = partyRepository.findById(partyId).orElse(null);
        partyRepository.endParty(partyId, PartyStatus.ENDED, now);
        memberRepository.deactivateAllMembers(partyId, now);
        partyStateService.deletePartyState(partyId);
        if (party != null) {
            eventPublisher.publishPartyEnded(partyId, party.getHostUserId(), party.getMovieId());
        }
    }

    private PartyResponse buildResponse(WatchParty party, List<PartyMember> members) {
        List<MemberResponse> memberResponses = members.stream()
            .map(m -> MemberResponse.builder()
                .userId(m.getUserId())
                .joinedAt(m.getJoinedAt())
                .host(m.getUserId().equals(party.getHostUserId()))
                .build())
            .toList();

        return PartyResponse.builder()
            .partyId(party.getPartyId())
            .movieId(party.getMovieId())
            .hostUserId(party.getHostUserId())
            .status(party.getStatus().name())
            .maxMembers(party.getMaxMembers())
            .memberCount(memberResponses.size())
            .currentPositionSecs(party.getCurrentPositionSecs())
            .members(memberResponses)
            .createdAt(party.getCreatedAt())
            .expiresAt(party.getExpiresAt())
            .build();
    }
}
