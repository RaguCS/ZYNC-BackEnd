package com.zync.notificationservice.kafka;

import com.zync.common.tracing.kafka.KafkaTraceExtractor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class StreamEventConsumer {

    private final NotificationEventRouter router;
    private final DlqPublisher            dlqPublisher;
    private final KafkaTraceExtractor     traceExtractor;

    @KafkaListener(topics = "streaming.events", groupId = "${spring.kafka.consumer.group-id}")
    public void consume(ConsumerRecord<String, String> record, Acknowledgment ack) {
        traceExtractor.extract(record);
        try {
            router.route(record.topic(), record.value());
            ack.acknowledge();
        } catch (Exception e) {
            log.error("streaming.events processing failed offset={}: {}", record.offset(), e.getMessage());
            dlqPublisher.publish(record, e);
            ack.acknowledge();
        } finally {
            traceExtractor.cleanup();
        }
    }
}
