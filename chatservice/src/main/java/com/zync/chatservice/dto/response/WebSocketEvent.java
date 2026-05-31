package com.zync.chatservice.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.time.Instant;
import java.util.Map;

/**
 * WebSocket event payloads broadcast via STOMP.
 *
 * Subscription: /topic/conversation.{convId}
 *
 * Event types from the API reference:
 *   MESSAGE_CREATED  → { messageId, senderId, type, content, mentions, replyToId, createdAt }
 *   MESSAGE_EDITED   → { messageId, newContent, editedAt }
 *   MESSAGE_DELETED  → { messageId, deleteType:"DELETE_FOR_EVERYONE", deletedAt }
 *   READ_RECEIPT     → { userId, lastReadMessageId, readAt }
 *   REACTION_ADDED   → { messageId, userId, emoji }
 *   TYPING_STARTED   → { userId, displayName }
 *   TYPING_STOPPED   → { userId, displayName }
 *
 * Subscription: /user/queue/notifications
 *   MENTION          → { notificationId, actor:{id,displayName,avatarUrl}, context:{conversationId, conversationTitle, messageId, preview} }
 *
 * Subscription: /user/queue/errors
 *   RATE_LIMITED     → { code:"RATE_LIMIT_EXCEEDED", message, retryAfter }
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WebSocketEvent {

    private String eventType;
    private String eventId;
    private String conversationId;
    private Instant timestamp;
    private Map<String, Object> payload;

    public static WebSocketEvent messageCreated(String convId, String eventId,
                                                 String messageId, String senderId, String type,
                                                 String content, java.util.List<String> mentions,
                                                 String replyToId, Instant createdAt) {
        return WebSocketEvent.builder()
                .eventType("MESSAGE_CREATED")
                .eventId(eventId)
                .conversationId(convId)
                .timestamp(createdAt)
                .payload(Map.of(
                        "messageId", messageId,
                        "senderId", senderId,
                        "type", type,
                        "content", content != null ? content : "",
                        "mentions", mentions != null ? mentions : java.util.List.of(),
                        "createdAt", createdAt.toString()
                ))
                .build();
    }

    public static WebSocketEvent messageEdited(String convId, String messageId,
                                                String newContent, Instant editedAt) {
        return WebSocketEvent.builder()
                .eventType("MESSAGE_EDITED")
                .conversationId(convId)
                .timestamp(editedAt)
                .payload(Map.of(
                        "messageId", messageId,
                        "newContent", newContent,
                        "editedAt", editedAt.toString()
                ))
                .build();
    }

    public static WebSocketEvent messageDeleted(String convId, String messageId, Instant deletedAt) {
        return WebSocketEvent.builder()
                .eventType("MESSAGE_DELETED")
                .conversationId(convId)
                .timestamp(deletedAt)
                .payload(Map.of(
                        "messageId", messageId,
                        "deleteType", "DELETE_FOR_EVERYONE",
                        "deletedAt", deletedAt.toString()
                ))
                .build();
    }

    public static WebSocketEvent readReceipt(String convId, String userId,
                                              String lastReadMessageId, Instant readAt) {
        return WebSocketEvent.builder()
                .eventType("READ_RECEIPT")
                .conversationId(convId)
                .timestamp(readAt)
                .payload(Map.of(
                        "userId", userId,
                        "lastReadMessageId", lastReadMessageId,
                        "readAt", readAt.toString()
                ))
                .build();
    }

    public static WebSocketEvent reactionAdded(String convId, String messageId,
                                                String userId, String emoji) {
        return WebSocketEvent.builder()
                .eventType("REACTION_ADDED")
                .conversationId(convId)
                .timestamp(Instant.now())
                .payload(Map.of(
                        "messageId", messageId,
                        "userId", userId,
                        "emoji", emoji
                ))
                .build();
    }

    public static WebSocketEvent rateLimited(String message, int retryAfter) {
        return WebSocketEvent.builder()
                .eventType("RATE_LIMITED")
                .timestamp(Instant.now())
                .payload(Map.of(
                        "code", "RATE_LIMIT_EXCEEDED",
                        "message", message,
                        "retryAfter", retryAfter
                ))
                .build();
    }
}

