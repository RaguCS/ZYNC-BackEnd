package com.zync.chatservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.chatservice.dto.event.ChatEvent;
import com.zync.chatservice.model.enums.ChatEventType;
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
import java.util.List;
import java.util.Map;

/**
 * Publishes chat events to Kafka topics:
 *   - {@code chat.messages}  — message lifecycle events (create/edit/delete/forward, reactions, polls, receipts)
 *   - {@code chat.mentions}  — mention events (consumed by Notification Service)
 *
 * All publishes are fire-and-forget (async). Trace context is injected via
 * {@link KafkaTracePropagator} so downstream consumers can link back to
 * the original request trace in Jaeger.
 */
@Component
@RequiredArgsConstructor
public class ChatEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ChatEventPublisher.class);
    private static final String TOPIC_MESSAGES = "chat.messages";
    private static final String TOPIC_MENTIONS = "chat.mentions";
    private static final String TOPIC_TYPING  = "chat.typing";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator kafkaTracePropagator;
    private final FeatureFlags featureFlags;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    // ── Message Events ──

    @Async
    public void publishMessageCreated(String convId, String messageId, String userId) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.MESSAGE_CREATED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .build());
    }

    @Async
    public void publishMessageEdited(String convId, String messageId, String userId) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.MESSAGE_EDITED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .build());
    }

    @Async
    public void publishMessageDeleted(String convId, String messageId, String userId, String scope) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.MESSAGE_DELETED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("scope", scope))
                .build());
    }

    @Async
    public void publishMessageForwarded(String sourceConvId, String sourceMessageId,
                                         String targetConvId, String newMessageId, String userId) {
        publish(TOPIC_MESSAGES, targetConvId, ChatEvent.builder()
                .eventType(ChatEventType.MESSAGE_FORWARDED)
                .conversationId(targetConvId)
                .messageId(newMessageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("sourceConversationId", sourceConvId, "sourceMessageId", sourceMessageId))
                .build());
    }

    // ── Reaction Events ──

    @Async
    public void publishReactionAdded(String convId, String messageId, String userId, String emoji) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.REACTION_ADDED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("emoji", emoji))
                .build());
    }

    @Async
    public void publishReactionRemoved(String convId, String messageId, String userId, String emoji) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.REACTION_REMOVED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("emoji", emoji))
                .build());
    }

    // ── Read Receipt Events ──

    @Async
    public void publishReadReceipt(String convId, String messageId, String userId) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.READ_RECEIPT)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .build());
    }

    // ── Poll Events ──

    @Async
    public void publishPollCreated(String convId, String messageId, String userId, String pollId) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.POLL_CREATED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("pollId", pollId))
                .build());
    }

    @Async
    public void publishPollVoted(String convId, String messageId, String userId, String pollId,
                                  List<String> optionIds) {
        publish(TOPIC_MESSAGES, convId, ChatEvent.builder()
                .eventType(ChatEventType.POLL_VOTED)
                .conversationId(convId)
                .messageId(messageId)
                .userId(userId)
                .occurredAt(Instant.now())
                .metadata(Map.of("pollId", pollId, "optionIds", optionIds))
                .build());
    }

    // ── Mention Events (separate topic for Notification Service) ──

    @Async
    public void publishMentions(String convId, String messageId, String userId,
                                 List<String> mentionedUserIds) {
        for (String mentionedUserId : mentionedUserIds) {
            publish(TOPIC_MENTIONS, mentionedUserId, ChatEvent.builder()
                    .eventType(ChatEventType.USER_MENTIONED)
                    .conversationId(convId)
                    .messageId(messageId)
                    .userId(userId)
                    .occurredAt(Instant.now())
                    .metadata(Map.of("mentionedUserId", mentionedUserId))
                    .build());
        }
    }

    // ── Typing Events (ephemeral, 1min retention) ──

    @Async
    public void publishTypingStarted(String convId, String userId, String displayName) {
        publish(TOPIC_TYPING, convId, ChatEvent.builder()
                .eventType(ChatEventType.TYPING_STARTED)
                .conversationId(convId)
                .userId(userId)
                .username(displayName)
                .occurredAt(Instant.now())
                .build());
    }

    @Async
    public void publishTypingStopped(String convId, String userId, String displayName) {
        publish(TOPIC_TYPING, convId, ChatEvent.builder()
                .eventType(ChatEventType.TYPING_STOPPED)
                .conversationId(convId)
                .userId(userId)
                .username(displayName)
                .occurredAt(Instant.now())
                .build());
    }

    // ── Internal ──

    private void publish(String topic, String key, ChatEvent event) {
        if (!featureFlags.isKafkaEnabled()) return;
        try {
            String json = objectMapper.writeValueAsString(event);
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, key, json);
            kafkaTracePropagator.inject(record);
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish chat event {} to {} for conv {}: {}",
                            event.getEventType(), topic, event.getConversationId(), ex.getMessage());
                } else {
                    log.debug("Published chat event {} → {}[{}]",
                            event.getEventType(), topic, result.getRecordMetadata().partition());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize chat event: {}", e.getMessage());
        }
    }
}

