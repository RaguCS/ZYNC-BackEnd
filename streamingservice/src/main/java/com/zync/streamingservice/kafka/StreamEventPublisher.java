package com.zync.streamingservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.kafka.KafkaTracePropagator;
import com.zync.streamingservice.dto.event.StreamEvent;
import com.zync.streamingservice.model.enums.StreamEventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class StreamEventPublisher {

    private static final String TOPIC = "streaming.events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator kafkaTracePropagator;
    private final FeatureFlags featureFlags;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Async
    public void publishStreamStarted(String userId, String movieId, String tokenId,
                                     String tier, String partyId) {
        publish(StreamEvent.builder()
            .eventType(StreamEventType.STREAM_STARTED)
            .userId(userId)
            .movieId(movieId)
            .tokenId(tokenId)
            .tier(tier)
            .partyId(partyId)
            .occurredAt(Instant.now())
            .build());
    }

    @Async
    public void publishStreamStopped(String userId, String movieId, String tokenId) {
        publish(StreamEvent.builder()
            .eventType(StreamEventType.STREAM_STOPPED)
            .userId(userId)
            .movieId(movieId)
            .tokenId(tokenId)
            .occurredAt(Instant.now())
            .build());
    }

    private void publish(StreamEvent event) {
        if (!featureFlags.isKafkaEnabled()) return;
        try {
            String json = objectMapper.writeValueAsString(event);
            ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, event.getMovieId(), json);
            kafkaTracePropagator.inject(record);
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish stream event {} for movie={}: {}",
                        event.getEventType(), event.getMovieId(), ex.getMessage());
                } else {
                    log.debug("Published stream event {} for user={} movie={} → partition {}",
                        event.getEventType(), event.getUserId(), event.getMovieId(),
                        result.getRecordMetadata().partition());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize stream event: {}", e.getMessage());
        }
    }
}
