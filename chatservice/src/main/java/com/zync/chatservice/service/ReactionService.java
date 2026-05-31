package com.zync.chatservice.service;

import com.zync.chatservice.dto.request.ReactionRequest;
import com.zync.chatservice.dto.response.ReactionListResponse;
import com.zync.chatservice.kafka.ChatEventPublisher;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.chatservice.model.entity.Message;
import com.zync.chatservice.model.entity.Reaction;
import com.zync.chatservice.model.entity.User;
import com.zync.chatservice.repository.MessageRepository;
import com.zync.chatservice.repository.ReactionRepository;
import com.zync.chatservice.repository.UserRepository;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReactionService {

    private final ReactionRepository reactionRepository;
    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final UserResolver userResolver;
    private final ChatEventPublisher chatEventPublisher;
    private final SimpMessagingTemplate messagingTemplate;

    /** #24 — POST .../reactions — Add reaction
     * Request: { "emoji": "👍" }
     * Response 201: { messageId, userId, emoji, createdAt }
     * Errors: 409 ALREADY_REACTED, 404 MESSAGE_NOT_FOUND
     */
    @Transactional
    @Traced("addReaction")
    public ReactionListResponse.ReactionCreated addReaction(String userId, String convId,
                                                             String messageId, ReactionRequest request) {
        if (reactionRepository.existsByMessageIdAndUserIdAndEmoji(messageId, userId, request.getEmoji())) {
            throw new ApiException(ErrorCode.ALREADY_REACTED);
        }

        Message message = messageRepository.findByIdAndConversationId(messageId, convId)
                .orElseThrow(() -> new ApiException(ErrorCode.MESSAGE_NOT_FOUND));
        User user = userResolver.resolveUser(userId);

        Reaction reaction = Reaction.builder()
                .message(message)
                .user(user)
                .emoji(request.getEmoji())
                .build();
        reactionRepository.save(reaction);

        // Publish Kafka event
        chatEventPublisher.publishReactionAdded(convId, messageId, userId, request.getEmoji());

        // Broadcast to WebSocket subscribers
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "REACTION_ADDED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", Map.of("messageId", messageId, "userId", userId, "emoji", request.getEmoji())
        ));

        return ReactionListResponse.ReactionCreated.builder()
                .messageId(messageId)
                .userId(userId)
                .emoji(request.getEmoji())
                .createdAt(reaction.getCreatedAt())
                .build();
    }

    /** Endpoint #25 — GET /conversations/:convId/messages/:messageId/reactions */
    @Traced("getReactions")
    public ReactionListResponse getReactions(String userId, String messageId) {
        List<Reaction> reactions = reactionRepository.findByMessageId(messageId);

        Map<String, List<Reaction>> byEmoji = reactions.stream()
                .collect(Collectors.groupingBy(Reaction::getEmoji));

        Map<String, Integer> summary = new LinkedHashMap<>();
        List<ReactionListResponse.ReactionDetail> details = new ArrayList<>();

        byEmoji.forEach((emoji, rxns) -> {
            summary.put(emoji, rxns.size());
            details.add(ReactionListResponse.ReactionDetail.builder()
                    .emoji(emoji)
                    .count(rxns.size())
                    .reactors(rxns.stream()
                            .map(r -> ReactionListResponse.Reactor.builder()
                                    .id(r.getUser().getId())
                                    .displayName(r.getUser().getDisplayName())
                                    .build())
                            .toList())
                    .build());
        });

        List<String> myReactions = reactionRepository.findByMessageIdAndUserId(messageId, userId)
                .stream().map(Reaction::getEmoji).toList();

        return ReactionListResponse.builder()
                .total(reactions.size())
                .summary(summary)
                .details(details)
                .myReactions(myReactions)
                .build();
    }

    /** Endpoint #26 — DELETE /conversations/:convId/messages/:messageId/reactions/:emoji */
    @Transactional
    @Traced("removeReaction")
    public void removeReaction(String userId, String convId, String messageId, String emoji) {
        reactionRepository.deleteByMessageIdAndUserIdAndEmoji(messageId, userId, emoji);

        // Publish Kafka event
        chatEventPublisher.publishReactionRemoved(convId, messageId, userId, emoji);

        // Broadcast to WebSocket subscribers
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) Map.of(
                "eventType", "REACTION_REMOVED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", Map.of("messageId", messageId, "userId", userId, "emoji", emoji)
        ));
    }
}
