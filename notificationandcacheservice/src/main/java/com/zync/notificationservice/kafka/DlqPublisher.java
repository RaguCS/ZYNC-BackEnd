package com.zync.notificationservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.common.tracing.kafka.KafkaTracePropagator;
import com.zync.notificationservice.dto.event.DlqEnvelope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class DlqPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator          kafkaTracePropagator;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Value("${notification.dlq.topic:notification.dlq}")
    private String dlqTopic;

    @Value("${notification.dlq.max-retries:3}")
    private int maxRetries;

    /** Called by consumers on first failure — retryCount starts at 0. */
    public void publish(ConsumerRecord<String, String> record, Throwable cause) {
        publish(record.topic(), record.key(), record.value(), 0, cause.getMessage());
    }

    /** Called by DlqRetryConsumer when a retry attempt itself fails. */
    public void republish(DlqEnvelope failed, Throwable cause) {
        publish(failed.getOriginalTopic(), failed.getOriginalKey(),
                failed.getOriginalPayload(), failed.getRetryCount() + 1, cause.getMessage());
    }

    private void publish(String originalTopic, String key, String payload,
                         int retryCount, String errorMessage) {
        DlqEnvelope envelope = DlqEnvelope.builder()
            .originalTopic(originalTopic)
            .originalKey(key)
            .originalPayload(payload)
            .retryCount(retryCount)
            .maxRetries(maxRetries)
            .errorMessage(errorMessage)
            .failedAt(Instant.now())
            .build();
        try {
            String json = objectMapper.writeValueAsString(envelope);
            ProducerRecord<String, String> record = new ProducerRecord<>(dlqTopic, key, json);
            kafkaTracePropagator.inject(record);   // carry the trace into the DLQ record
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("CRITICAL: failed to write to DLQ topic={} key={}: {}",
                        originalTopic, key, ex.getMessage());
                } else {
                    log.warn("DLQ: queued failed record from topic={} retryCount={} error='{}'",
                        originalTopic, retryCount, errorMessage);
                }
            });
        } catch (JsonProcessingException e) {
            log.error("CRITICAL: cannot serialize DLQ envelope: {}", e.getMessage());
        }
    }
}
