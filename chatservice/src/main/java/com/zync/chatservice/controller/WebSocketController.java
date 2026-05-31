package com.zync.chatservice.controller;

import com.zync.chatservice.dto.request.TypingRequest;
import com.zync.chatservice.kafka.ChatEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.time.Instant;
import java.util.Map;

/**
 * WebSocket Controller — Endpoints #41 to #44
 *
 * #41 — SUB  /topic/conversation.{convId}        → Conversation events (broadcast from services)
 * #42 — SEND /app/conversation.{convId}/typing    → Typing indicator
 * #43 — SUB  /user/queue/notifications            → Private notifications (sent from services)
 * #44 — SUB  /user/queue/errors                   → Client error feedback (sent from services)
 */
@Controller
@RequiredArgsConstructor
public class WebSocketController {

    private final SimpMessagingTemplate messagingTemplate;
    private final ChatEventPublisher chatEventPublisher;

    /**
     * #42 — SEND /app/conversation.{convId}/typing → Typing indicator
     *
     * Client sends:   SEND destination:/app/conversation.conv_abc123/typing { "typing": true }
     * Server broadcasts to: /topic/conversation.{convId}
     */
    @MessageMapping("/conversation.{convId}/typing")
    @SendTo("/topic/conversation.{convId}")
    public Map<String, Object> handleTyping(
            @DestinationVariable String convId,
            TypingRequest request,
            SimpMessageHeaderAccessor headerAccessor) {

        // Extract userId from STOMP session principal (set by WebSocketAuthInterceptor)
        String userId = "usr_anonymous";
        String displayName = "Anonymous";
        Principal principal = headerAccessor.getUser();
        if (principal != null) {
            userId = principal.getName();
            displayName = userId; // The principal name carries the userId
        }

        // Publish to Kafka (ephemeral topic, 1min retention)
        if (request.isTyping()) {
            chatEventPublisher.publishTypingStarted(convId, userId, displayName);
        } else {
            chatEventPublisher.publishTypingStopped(convId, userId, displayName);
        }

        return Map.of(
                "eventType", request.isTyping() ? "TYPING_STARTED" : "TYPING_STOPPED",
                "conversationId", convId,
                "timestamp", Instant.now().toString(),
                "payload", Map.of(
                        "userId", userId,
                        "displayName", displayName
                )
        );
    }

    // ---- Helper methods used by services to broadcast events ----

    /**
     * #41 — Broadcast conversation events (MESSAGE_CREATED, MESSAGE_EDITED, etc.)
     * Called from MessageService, ReactionService, etc.
     */
    public void broadcastConversationEvent(String convId, Map<String, Object> event) {
        messagingTemplate.convertAndSend("/topic/conversation." + convId, (Object) event);
    }

    /**
     * #43 — Send private notification to specific user
     * Called from NotificationService
     */
    public void sendUserNotification(String userId, Map<String, Object> notification) {
        messagingTemplate.convertAndSendToUser(userId, "/queue/notifications", notification);
    }

    /**
     * #44 — Send error feedback to specific user
     * Called from error handlers
     */
    public void sendUserError(String userId, Map<String, Object> error) {
        messagingTemplate.convertAndSendToUser(userId, "/queue/errors", error);
    }
}

