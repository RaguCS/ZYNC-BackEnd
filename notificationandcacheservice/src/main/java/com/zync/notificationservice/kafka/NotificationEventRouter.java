package com.zync.notificationservice.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.notificationservice.model.enums.NotificationType;
import com.zync.notificationservice.service.NotificationDispatchService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Central routing table: topic + payload → NotificationDispatchService call.
 * Used by all 6 Kafka consumers AND by DlqRetryConsumer for replay.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventRouter {

    private final NotificationDispatchService dispatchService;
    private final MeterRegistry meterRegistry;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    public void route(String topic, String payload) throws Exception {
        JsonNode node = objectMapper.readTree(payload);
        String eventType = node.path("eventType").asText();

        Counter.builder("notification.events.processed")
            .tag("topic", topic)
            .tag("event_type", eventType.isBlank() ? "unknown" : eventType)
            .description("Number of notification events processed by topic and event type")
            .register(meterRegistry)
            .increment();

        switch (topic) {
            case "user.events"       -> routeUserEvent(eventType, node);
            case "party.events"      -> routePartyEvent(eventType, node);
            case "chat.mentions"     -> routeChatMention(eventType, node);
            case "chat.messages"     -> routeChatMessage(eventType, node);
            case "auth.events"       -> routeAuthEvent(eventType, node);
            case "streaming.events"  -> routeStreamEvent(eventType, node);
            default -> log.warn("NotificationEventRouter: unknown topic '{}'", topic);
        }
    }

    // ── user.events ───────────────────────────────────────────────────────────

    private void routeUserEvent(String eventType, JsonNode node) {
        switch (eventType) {
            case "FRIEND_REQUEST_SENT" -> {
                String targetUserId   = node.path("targetUserId").asText(null);
                String sourceUserId   = node.path("userId").asText(null);
                String sourceUsername = node.path("username").asText("Someone");
                if (blank(targetUserId)) return;
                dispatchService.dispatch(targetUserId, NotificationType.FRIEND_REQUEST,
                    "New Friend Request",
                    sourceUsername + " sent you a friend request",
                    "FRIEND_REQUEST_SENT", sourceUserId, sourceUserId);
            }
            case "FRIEND_REQUEST_ACCEPTED" -> {
                String sourceUserId   = node.path("userId").asText(null);
                String targetUserId   = node.path("targetUserId").asText(null);
                String targetUsername = node.path("targetUsername").asText("Someone");
                if (blank(sourceUserId)) return;
                dispatchService.dispatch(sourceUserId, NotificationType.FRIEND_REQUEST_ACCEPTED,
                    "Friend Request Accepted",
                    targetUsername + " accepted your friend request",
                    "FRIEND_REQUEST_ACCEPTED", targetUserId, targetUserId);
            }
            case "USER_REGISTERED" -> {
                String userId   = node.path("userId").asText(null);
                String username = node.path("username").asText("there");
                if (blank(userId)) return;
                dispatchService.dispatch(userId, NotificationType.SYSTEM,
                    "Welcome to ZYNC!",
                    "Hi " + username + ", welcome! Start by browsing movies or creating a watch party.",
                    "USER_REGISTERED", null, null);
            }
            default -> log.debug("user.events: no notification for eventType={}", eventType);
        }
    }

    // ── party.events ──────────────────────────────────────────────────────────

    private void routePartyEvent(String eventType, JsonNode node) {
        switch (eventType) {
            case "PARTY_INVITE_SENT" -> {
                String invitedUserId = node.path("invitedUserId").asText(null);
                String hostUserId    = node.path("hostUserId").asText(null);
                String partyId       = node.path("partyId").asText(null);
                String movieId       = node.path("movieId").asText("a movie");
                if (blank(invitedUserId)) return;
                dispatchService.dispatch(invitedUserId, NotificationType.PARTY_INVITE,
                    "Watch Party Invitation",
                    "You've been invited to watch " + movieId + " together!",
                    "PARTY_INVITE_SENT", hostUserId, partyId);
            }
            case "PARTY_STARTED" -> log.info("party.events PARTY_STARTED: party={} host={}",
                node.path("partyId").asText(), node.path("hostUserId").asText());
            default -> log.debug("party.events: no notification for eventType={}", eventType);
        }
    }

    // ── chat.mentions ─────────────────────────────────────────────────────────

    private void routeChatMention(String eventType, JsonNode node) {
        if (!"USER_MENTIONED".equals(eventType)) return;
        String mentionerUserId   = node.path("userId").asText(null);
        String mentionerUsername = node.path("username").asText("Someone");
        String conversationId    = node.path("conversationId").asText(null);
        JsonNode mentionedIds    = node.path("metadata").path("mentionedUserIds");
        if (!mentionedIds.isArray()) return;
        for (JsonNode idNode : mentionedIds) {
            String mentionedUserId = idNode.asText(null);
            if (blank(mentionedUserId)) continue;
            dispatchService.dispatch(mentionedUserId, NotificationType.MENTION,
                "You were mentioned",
                mentionerUsername + " mentioned you in a conversation",
                "USER_MENTIONED", mentionerUserId, conversationId);
        }
    }

    // ── chat.messages ─────────────────────────────────────────────────────────

    private void routeChatMessage(String eventType, JsonNode node) {
        if (!"MESSAGE_CREATED".equals(eventType)) return;
        String recipientUserId = node.path("metadata").path("recipientUserId").asText(null);
        if (blank(recipientUserId)) return;
        String senderUsername = node.path("username").asText("Someone");
        String senderUserId   = node.path("userId").asText(null);
        String conversationId = node.path("conversationId").asText(null);
        dispatchService.dispatch(recipientUserId, NotificationType.NEW_MESSAGE,
            "New Message",
            senderUsername + " sent you a message",
            "MESSAGE_CREATED", senderUserId, conversationId);
    }

    // ── auth.events ───────────────────────────────────────────────────────────

    private void routeAuthEvent(String eventType, JsonNode node) {
        if (!"NEW_DEVICE_LOGIN".equals(eventType)) return;
        String userId     = node.path("userId").asText(null);
        String deviceName = node.path("deviceName").asText("an unknown device");
        String platform   = node.path("platform").asText("");
        if (blank(userId)) return;
        String detail = platform.isBlank() ? deviceName : deviceName + " (" + platform + ")";
        dispatchService.dispatch(userId, NotificationType.SYSTEM,
            "New Device Login",
            "Your account was accessed from " + detail + ". If this wasn't you, secure your account.",
            "NEW_DEVICE_LOGIN", null, null);
    }

    // ── streaming.events ──────────────────────────────────────────────────────

    private void routeStreamEvent(String eventType, JsonNode node) {
        if (!"STREAM_STARTED".equals(eventType)) return;
        String userId  = node.path("userId").asText(null);
        String movieId = node.path("movieId").asText("your movie");
        String partyId = node.path("partyId").asText(null);
        if (blank(userId) || blank(partyId)) return;
        dispatchService.dispatch(userId, NotificationType.STREAM_READY,
            "Stream Ready",
            "Your watch party stream for " + movieId + " is ready to play.",
            "STREAM_STARTED", null, partyId);
    }

    private boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
