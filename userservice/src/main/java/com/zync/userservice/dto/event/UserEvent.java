package com.zync.userservice.dto.event;

import com.zync.userservice.model.enums.UserEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * Kafka message payload for the {@code user.events} topic.
 * Serialized as JSON string via Jackson.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserEvent {
    /** Event type discriminator. */
    private UserEventType eventType;
    /** The user who triggered the event (actor). */
    private String userId;
    /** Username of the actor at event time. */
    private String username;
    /** Target user (for friend requests, blocks, etc.). Null for self-events. */
    private String targetUserId;
    /** Target username. */
    private String targetUsername;
    /** ISO-8601 timestamp when the event occurred. */
    private Instant occurredAt;
    /** Optional extra data (e.g., old tier, new tier for SUBSCRIPTION_CHANGED). */
    private Map<String, String> metadata;
}

