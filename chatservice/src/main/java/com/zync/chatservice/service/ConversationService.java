package com.zync.chatservice.service;

import com.zync.chatservice.dto.request.AddMembersRequest;
import com.zync.chatservice.dto.request.ConversationSettingsRequest;
import com.zync.chatservice.dto.request.CreateConversationRequest;
import com.zync.chatservice.dto.response.ConversationInboxResponse;
import com.zync.chatservice.dto.response.ConversationResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.chatservice.model.entity.Conversation;
import com.zync.chatservice.model.entity.ConversationMember;
import com.zync.chatservice.model.entity.Message;
import com.zync.chatservice.model.entity.User;
import com.zync.chatservice.model.enums.ConversationType;
import com.zync.chatservice.model.enums.MemberRole;
import com.zync.chatservice.model.enums.NotificationLevel;
import com.zync.chatservice.repository.*;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final MessageRepository messageRepository;
    private final UserResolver userResolver;

    /** #14 — POST /conversations — Create conversation
     * Request: { "type":"GROUP", "title", "description", "memberIds":[], "disappearingAfter", "isPublic" }
     * Response 201: { id, type, title, description, avatarUrl, isPublic, disappearingAfter, memberCount, createdBy, createdAt, updatedAt }
     */
    @Transactional
    @Traced("createConversation")
    public ConversationResponse createConversation(String userId, CreateConversationRequest request) {
        String convId = "conv_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        Conversation conversation = Conversation.builder()
                .id(convId)
                .type(ConversationType.valueOf(request.getType()))
                .title(request.getTitle())
                .description(request.getDescription())
                .isPublic(request.getIsPublic() != null && request.getIsPublic())
                .disappearingAfter(request.getDisappearingAfter())
                .createdBy(userId)
                .memberCount(request.getMemberIds().size() + 1)
                .lastActivityAt(Instant.now())
                .build();
        conversationRepository.saveAndFlush(conversation);

        // Add creator as OWNER
        User creator = userResolver.resolveUser(userId);
        ConversationMember ownerMember = ConversationMember.builder()
                .conversation(conversation)
                .user(creator)
                .role(MemberRole.OWNER)
                .build();
        memberRepository.save(ownerMember);

        // Add other members (skip creator — already added as OWNER)
        for (String memberId : request.getMemberIds()) {
            if (memberId.equals(userId)) continue; // skip creator
            User member = userResolver.resolveUser(memberId);
            ConversationMember cm = ConversationMember.builder()
                    .conversation(conversation)
                    .user(member)
                    .role(MemberRole.MEMBER)
                    .build();
            memberRepository.save(cm);
        }

        return mapToConversationResponse(conversation);
    }

    /** Endpoint #15 — GET /conversations */
    @Traced("getInbox")
    public List<ConversationInboxResponse> getInbox(String userId, int limit, boolean archived) {
        List<Conversation> conversations = conversationRepository
                .findUserConversations(userId, archived, PageRequest.of(0, limit));

        List<ConversationInboxResponse> result = new ArrayList<>();
        for (Conversation conv : conversations) {
            ConversationMember cm = memberRepository.findByConversationIdAndUserId(conv.getId(), userId)
                    .orElse(null);

            ConversationInboxResponse.LastMessage lastMsg = null;
            Message latestMessage = messageRepository.findTopByConversationIdOrderByCreatedAtDesc(conv.getId())
                    .orElse(null);
            if (latestMessage != null) {
                lastMsg = ConversationInboxResponse.LastMessage.builder()
                        .id(latestMessage.getId())
                        .content(latestMessage.getContent())
                        .senderId(latestMessage.getSender().getId())
                        .senderDisplayName(latestMessage.getSender().getDisplayName())
                        .type(latestMessage.getType().name())
                        .createdAt(latestMessage.getCreatedAt())
                        .build();
            }

            result.add(ConversationInboxResponse.builder()
                    .id(conv.getId())
                    .type(conv.getType().name())
                    .title(conv.getTitle())
                    .avatarUrl(conv.getAvatarUrl())
                    .memberCount(conv.getMemberCount())
                    .lastMessage(lastMsg)
                    .unreadCount(cm != null ? cm.getUnreadCount() : 0)
                    .mutedUntil(cm != null ? cm.getMutedUntil() : null)
                    .notifications(cm != null ? cm.getNotifications().name() : null)
                    .lastReadMessageId(cm != null ? cm.getLastReadMessageId() : null)
                    .lastActivityAt(conv.getLastActivityAt())
                    .build());
        }
        return result;
    }

    /** #16 — PATCH /conversations/:convId/settings
     * Request: { "mutedUntil", "notifications":"ALL|MENTIONS|NONE", "disappearingAfter" }
     */
    @Transactional
    @Traced("updateConversationSettings")
    public ConversationResponse updateSettings(String userId, String convId, ConversationSettingsRequest request) {
        Conversation conversation = conversationRepository.findById(convId)
                .orElseThrow(() -> new ApiException(ErrorCode.CONVERSATION_NOT_FOUND));
        ConversationMember cm = memberRepository.findByConversationIdAndUserId(convId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_A_MEMBER));

        if (request.getMutedUntil() != null) cm.setMutedUntil(request.getMutedUntil());
        if (request.getNotifications() != null)
            cm.setNotifications(NotificationLevel.valueOf(request.getNotifications()));
        if (request.getDisappearingAfter() != null)
            conversation.setDisappearingAfter(request.getDisappearingAfter());

        memberRepository.save(cm);
        conversationRepository.save(conversation);
        return mapToConversationResponse(conversation);
    }

    /** #17 — POST /conversations/:convId/members — Add members
     * Request: { "memberIds": ["usr_new1", "usr_new2"] }
     * Requires ADMIN or OWNER role. Returns 403 otherwise.
     */
    @Transactional
    @Traced("addMembers")
    public ConversationResponse addMembers(String userId, String convId, AddMembersRequest request) {
        Conversation conversation = conversationRepository.findById(convId)
                .orElseThrow(() -> new ApiException(ErrorCode.CONVERSATION_NOT_FOUND));

        memberRepository.findByConversationIdAndUserId(convId, userId)
                .filter(cm -> cm.getRole() == MemberRole.ADMIN || cm.getRole() == MemberRole.OWNER)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN_ROLE, "Requires ADMIN or OWNER role"));

        for (String memberId : request.getMemberIds()) {
            if (!memberRepository.existsByConversationIdAndUserId(convId, memberId)) {
                User member = userResolver.resolveUser(memberId);
                ConversationMember cm = ConversationMember.builder()
                        .conversation(conversation)
                        .user(member)
                        .role(MemberRole.MEMBER)
                        .build();
                memberRepository.save(cm);
            }
        }

        conversation.setMemberCount(memberRepository.countByConversationId(convId));
        conversationRepository.save(conversation);
        return mapToConversationResponse(conversation);
    }

    private ConversationResponse mapToConversationResponse(Conversation conv) {
        return ConversationResponse.builder()
                .id(conv.getId())
                .type(conv.getType().name())
                .title(conv.getTitle())
                .description(conv.getDescription())
                .avatarUrl(conv.getAvatarUrl())
                .isPublic(conv.isPublic())
                .disappearingAfter(conv.getDisappearingAfter())
                .memberCount(conv.getMemberCount())
                .createdBy(conv.getCreatedBy())
                .createdAt(conv.getCreatedAt())
                .updatedAt(conv.getUpdatedAt())
                .build();
    }
}
