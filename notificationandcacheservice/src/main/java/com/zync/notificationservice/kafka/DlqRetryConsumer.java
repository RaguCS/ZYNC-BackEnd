package com.zync.notificationservice.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.common.tracing.kafka.KafkaTraceExtractor;
import com.zync.notificationservice.dto.event.DlqEnvelope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Retries failed notification events from notification.dlq.
 *
 * Exponential backoff (applied via Thread.sleep before re-routing):
 *   retryCount 0 → wait  5s  (1st retry)
 *   retryCount 1 → wait 30s  (2nd retry)
 *   retryCount 2 → wait 120s (3rd retry)
 *   retryCount >= maxRetries → log permanently dead, ack without re-routing
 *
 * Trace context is extracted from the DLQ record headers, linking the retry
 * log entries to the original request trace in Jaeger.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DlqRetryConsumer {

    private static final long[] BACKOFF_SECONDS = {5, 30, 120};

    private final NotificationEventRouter router;
    private final DlqPublisher            dlqPublisher;
    private final KafkaTraceExtractor     traceExtractor;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @KafkaListener(topics = "${notification.dlq.topic:notification.dlq}",
                   groupId = "${spring.kafka.consumer.group-id}-dlq")
    public void consume(ConsumerRecord<String, String> record, Acknowledgment ack) {
        traceExtractor.extract(record);
        try {
            DlqEnvelope envelope;
            try {
                envelope = objectMapper.readValue(record.value(), DlqEnvelope.class);
            } catch (Exception e) {
                log.error("DLQ: cannot deserialize envelope offset={} — dropping: {}",
                    record.offset(), e.getMessage());
                ack.acknowledge();
                return;
            }

            int retryCount = envelope.getRetryCount();
            int maxRetries = envelope.getMaxRetries();

            if (retryCount >= maxRetries) {
                log.error("DLQ: permanently dead after {} retries — topic={} key={} error='{}'",
                    retryCount, envelope.getOriginalTopic(), envelope.getOriginalKey(),
                    envelope.getErrorMessage());
                ack.acknowledge();
                return;
            }

            long backoffMs = backoffFor(retryCount) * 1000L;
            log.info("DLQ: retry {} of {} in {}s — topic={} key={}",
                retryCount + 1, maxRetries, backoffMs / 1000,
                envelope.getOriginalTopic(), envelope.getOriginalKey());

            try {
                Thread.sleep(backoffMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                ack.acknowledge();
                return;
            }

            try {
                router.route(envelope.getOriginalTopic(), envelope.getOriginalPayload());
                log.info("DLQ: retry {} succeeded — topic={}", retryCount + 1, envelope.getOriginalTopic());
            } catch (Exception e) {
                log.warn("DLQ: retry {} failed — topic={} error='{}'",
                    retryCount + 1, envelope.getOriginalTopic(), e.getMessage());
                dlqPublisher.republish(envelope, e);
            }

            ack.acknowledge();
        } finally {
            traceExtractor.cleanup();
        }
    }

    private long backoffFor(int retryCount) {
        if (retryCount < BACKOFF_SECONDS.length) {
            return BACKOFF_SECONDS[retryCount];
        }
        return BACKOFF_SECONDS[BACKOFF_SECONDS.length - 1];
    }
}
