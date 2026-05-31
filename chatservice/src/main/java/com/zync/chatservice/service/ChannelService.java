package com.zync.chatservice.service;

import com.zync.chatservice.dto.request.BanMemberRequest;
import com.zync.chatservice.dto.response.ChannelDiscoverResponse;
import com.zync.chatservice.dto.response.StreamResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.chatservice.model.entity.Conversation;
import com.zync.chatservice.model.enums.ConversationType;
import com.zync.chatservice.repository.ConversationMemberRepository;
import com.zync.chatservice.repository.ConversationRepository;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChannelService {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;

    /** Endpoint #29 — GET /channels/discover */
    @Traced("discoverChannels")
    public List<ChannelDiscoverResponse> discoverChannels(String userId, String query, int limit) {
        List<Conversation> channels;
        if (query != null && !query.isBlank()) {
            channels = conversationRepository.discoverChannels(query, PageRequest.of(0, limit));
        } else {
            channels = conversationRepository.findByIsPublicTrueAndType(
                    ConversationType.CHANNEL, PageRequest.of(0, limit));
        }

        return channels.stream().map(ch -> ChannelDiscoverResponse.builder()
                .id(ch.getId())
                .type(ch.getType().name())
                .title(ch.getTitle())
                .description(ch.getDescription())
                .avatarUrl(ch.getAvatarUrl())
                .memberCount(ch.getMemberCount())
                .isJoined(memberRepository.existsByConversationIdAndUserId(ch.getId(), userId))
                .createdAt(ch.getCreatedAt())
                .build()).toList();
    }

    /** Endpoint #30 — POST /channels/:channelId/stream/start */
    @Transactional
    @Traced("startStream")
    public StreamResponse startStream(String userId, String channelId) {
        Conversation channel = conversationRepository.findById(channelId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHANNEL_NOT_FOUND));

        // TODO: Verify OWNER role
        String streamId = "stream_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        return StreamResponse.builder()
                .streamId(streamId)
                .channelId(channelId)
                .startedAt(Instant.now())
                .status("LIVE")
                .build();
    }

    /** Endpoint #31 — POST /channels/:channelId/ban/:userId */
    @Transactional
    @Traced("banMember")
    public void banMember(String actorUserId, String channelId, String targetUserId, BanMemberRequest request) {
        conversationRepository.findById(channelId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHANNEL_NOT_FOUND));

        // TODO: Verify MODERATOR, ADMIN, or OWNER role of actorUserId
        // TODO: Store ban with reason and duration in a dedicated table
        // TODO: Remove target user from channel members
        memberRepository.findByConversationIdAndUserId(channelId, targetUserId)
                .ifPresent(memberRepository::delete);
    }
}
