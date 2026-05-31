package com.zync.authservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.authservice.dto.event.AuthEvent;
import com.zync.authservice.model.enums.AuthEventType;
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
 * Publishes authentication events to the {@code auth.events} Kafka topic.
 * All publishes are fire-and-forget (async) — a failed publish must never
 * block the auth flow. Trace context is injected into Kafka record headers
 * so downstream consumers (Notification Service, Analytics) can link back
 * to the original request trace in Jaeger.
 */
@Component
@RequiredArgsConstructor
public class AuthEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AuthEventPublisher.class);
    private static final String TOPIC = "auth.events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator kafkaTracePropagator;
    private final FeatureFlags featureFlags;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    /**
     * Publish a USER_REGISTERED event after successful registration.
     */
    @Async
    public void publishUserRegistered(String userId, String username, String deviceId, String platform) {
        publish(AuthEvent.builder()
                .eventType(AuthEventType.USER_REGISTERED)
                .userId(userId)
                .username(username)
                .deviceId(deviceId)
                .platform(platform)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish a NEW_DEVICE_LOGIN event when a user logs in from a new/existing device.
     */
    @Async
    public void publishNewDeviceLogin(String userId, String username, String deviceId,
                                      String deviceName, String platform) {
        publish(AuthEvent.builder()
                .eventType(AuthEventType.NEW_DEVICE_LOGIN)
                .userId(userId)
                .username(username)
                .deviceId(deviceId)
                .deviceName(deviceName)
                .platform(platform)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish a LOGOUT event when a user logs out (token revoked).
     */
    @Async
    public void publishLogout(String userId, String deviceId) {
        publish(AuthEvent.builder()
                .eventType(AuthEventType.LOGOUT)
                .userId(userId)
                .deviceId(deviceId)
                .occurredAt(Instant.now())
                .build());
    }

    /**
     * Publish a TOKEN_REFRESHED event when a refresh token is rotated.
     */
    @Async
    public void publishTokenRefreshed(String userId, String deviceId) {
        publish(AuthEvent.builder()
                .eventType(AuthEventType.TOKEN_REFRESHED)
                .userId(userId)
                .deviceId(deviceId)
                .occurredAt(Instant.now())
                .build());
    }

    // ── Internal ──

    private void publish(AuthEvent event) {
        if (!featureFlags.isKafkaEnabled()) return;
        try {
            String json = objectMapper.writeValueAsString(event);
            ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, event.getUserId(), json);
            kafkaTracePropagator.inject(record);
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish auth event {} for user {}: {}",
                            event.getEventType(), event.getUserId(), ex.getMessage());
                } else {
                    log.debug("Published auth event {} for user {} → partition {}",
                            event.getEventType(), event.getUserId(),
                            result.getRecordMetadata().partition());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize auth event: {}", e.getMessage());
        }
    }
}

