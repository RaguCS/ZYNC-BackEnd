package com.zync.movieservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.kafka.KafkaTracePropagator;
import com.zync.movieservice.dto.event.MovieEvent;
import com.zync.movieservice.model.enums.MovieEventType;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
public class MovieEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(MovieEventPublisher.class);
    private static final String TOPIC = "streaming.events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator kafkaTracePropagator;
    private final FeatureFlags featureFlags;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Async
    public void publishMovieAdded(String movieId, String title, String status, boolean isPremium) {
        publish(MovieEvent.builder()
            .eventType(MovieEventType.MOVIE_ADDED)
            .movieId(movieId)
            .title(title)
            .status(status)
            .isPremium(isPremium)
            .occurredAt(Instant.now())
            .build());
    }

    @Async
    public void publishMovieUpdated(String movieId, String title, String status, boolean isPremium) {
        publish(MovieEvent.builder()
            .eventType(MovieEventType.MOVIE_UPDATED)
            .movieId(movieId)
            .title(title)
            .status(status)
            .isPremium(isPremium)
            .occurredAt(Instant.now())
            .build());
    }

    @Async
    public void publishMovieArchived(String movieId) {
        publish(MovieEvent.builder()
            .eventType(MovieEventType.MOVIE_ARCHIVED)
            .movieId(movieId)
            .occurredAt(Instant.now())
            .build());
    }

    private void publish(MovieEvent event) {
        if (!featureFlags.isKafkaEnabled()) return;
        try {
            String json = objectMapper.writeValueAsString(event);
            ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, event.getMovieId(), json);
            kafkaTracePropagator.inject(record);
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish movie event {} for movie {}: {}",
                        event.getEventType(), event.getMovieId(), ex.getMessage());
                } else {
                    log.debug("Published movie event {} for movie {} → partition {}",
                        event.getEventType(), event.getMovieId(),
                        result.getRecordMetadata().partition());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize movie event: {}", e.getMessage());
        }
    }
}
