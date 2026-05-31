package com.zync.authservice.dto.event;

import com.zync.authservice.model.enums.AuthEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * Kafka message payload for the {@code auth.events} topic.
 * Serialized as JSON string via Jackson.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthEvent {
    /** Event type discriminator. */
    private AuthEventType eventType;
    /** The user this event relates to. */
    private String userId;
    /** Username at the time of the event. */
    private String username;
    /** Device ID (login/logout events). */
    private String deviceId;
    /** Device name (for NEW_DEVICE_LOGIN). */
    private String deviceName;
    /** Platform (IOS, ANDROID, WEB, DESKTOP). */
    private String platform;
    /** ISO-8601 timestamp when the event occurred. */
    private Instant occurredAt;
    /** Optional extra data (e.g., IP address, user-agent). */
    private Map<String, String> metadata;
}

