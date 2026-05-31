package com.zync.userservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.userservice.dto.event.UserEvent;
import com.zync.userservice.model.enums.UserEventType;
import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.kafka.KafkaTracePropagator;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Publishes user-domain events to the {@code user.events} Kafka topic.
 * All publishes are fire-and-forget (async) — a failed publish must never
 * block the user flow. Trace context is injected into Kafka record headers
 * so downstream consumers (Notification Service, Analytics) can link back
 * to the original request trace in Jaeger.
 */
@Component
@RequiredArgsConstructor
public class UserEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(UserEventPublisher.class);
    private static final String TOPIC = "user.events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator kafkaTracePropagator;
    private final FeatureFlags featureFlags;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    /**
     * Publish USER_REGISTERED — called by gRPC handler when Auth creates the profile.
     */
    @Async
    public void publishUserRegistered(String userId, String username) {
        publish(UserEvent.builder()
                .eventType(UserEventType.USER_REGISTERED)
                .userId(userId).username(username)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish PROFILE_UPDATED — called after PATCH /users/me.
     */
    @Async
    public void publishProfileUpdated(String userId, String username) {
        publish(UserEvent.builder()
                .eventType(UserEventType.PROFILE_UPDATED)
                .userId(userId).username(username)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish FRIEND_REQUEST_SENT — called after POST /users/me/contacts.
     */
    @Async
    public void publishFriendRequestSent(String userId, String username,
                                         String targetUserId, String targetUsername) {
        publish(UserEvent.builder()
                .eventType(UserEventType.FRIEND_REQUEST_SENT)
                .userId(userId).username(username)
                .targetUserId(targetUserId).targetUsername(targetUsername)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish FRIEND_REQUEST_ACCEPTED — called after PATCH /users/me/contacts/:userId with status=ACCEPTED.
     */
    @Async
    public void publishFriendRequestAccepted(String userId, String username,
                                             String targetUserId, String targetUsername) {
        publish(UserEvent.builder()
                .eventType(UserEventType.FRIEND_REQUEST_ACCEPTED)
                .userId(userId).username(username)
                .targetUserId(targetUserId).targetUsername(targetUsername)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish FRIEND_REQUEST_REJECTED — called after PATCH /users/me/contacts/:userId with status=REJECTED.
     */
    @Async
    public void publishFriendRequestRejected(String userId, String username,
                                             String targetUserId, String targetUsername) {
        publish(UserEvent.builder()
                .eventType(UserEventType.FRIEND_REQUEST_REJECTED)
                .userId(userId).username(username)
                .targetUserId(targetUserId).targetUsername(targetUsername)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish USER_BLOCKED — called after POST /users/me/blocks.
     */
    @Async
    public void publishUserBlocked(String userId, String targetUserId) {
        publish(UserEvent.builder()
                .eventType(UserEventType.USER_BLOCKED)
                .userId(userId).targetUserId(targetUserId)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish USER_UNBLOCKED — called after DELETE /users/me/blocks/:userId.
     */
    @Async
    public void publishUserUnblocked(String userId, String targetUserId) {
        publish(UserEvent.builder()
                .eventType(UserEventType.USER_UNBLOCKED)
                .userId(userId).targetUserId(targetUserId)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish SUBSCRIPTION_CHANGED — called after POST /subscriptions/upgrade.
     */
    @Async
    public void publishSubscriptionChanged(String userId, String oldTier, String newTier) {
        publish(UserEvent.builder()
                .eventType(UserEventType.SUBSCRIPTION_CHANGED)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("oldTier", oldTier, "newTier", newTier))
                .build());
    }

    // ── Internal ──

    private void publish(UserEvent event) {
        if (!featureFlags.isKafkaEnabled()) return;
        try {
            String json = objectMapper.writeValueAsString(event);
            ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, event.getUserId(), json);
            kafkaTracePropagator.inject(record);
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish user event {} for user {}: {}",
                            event.getEventType(), event.getUserId(), ex.getMessage());
                } else {
                    log.debug("Published user event {} for user {} → partition {}",
                            event.getEventType(), event.getUserId(),
                            result.getRecordMetadata().partition());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize user event: {}", e.getMessage());
        }
    }
}

