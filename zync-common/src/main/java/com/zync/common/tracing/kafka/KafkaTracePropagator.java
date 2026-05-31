package com.zync.common.tracing.kafka;

import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.TraceContext;
import com.zync.common.tracing.TraceContextHolder;
import com.zync.common.tracing.TraceIdGenerator;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Headers;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Injects trace context into Kafka record headers before publishing.
 * Creates a child span so the consumer is linked to the producer.
 * <p>
 * When {@code zync.features.tracing.kafka-propagation=false}, this becomes a no-op.
 *
 * <pre>
 * ProducerRecord&lt;String, String&gt; record = new ProducerRecord&lt;&gt;("topic", key, value);
 * kafkaTracePropagator.inject(record);
 * kafkaTemplate.send(record);
 * </pre>
 */
@Component
@ConditionalOnClass(name = "org.apache.kafka.clients.producer.ProducerRecord")
public class KafkaTracePropagator {

    @Value("${spring.application.name:unknown-service}")
    private String serviceName;

    private final FeatureFlags featureFlags;

    public KafkaTracePropagator(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    public <K, V> void inject(ProducerRecord<K, V> record) {
        // Feature flag: Kafka trace propagation disabled -> skip injection
        if (!featureFlags.isTracingEnabled() || !featureFlags.getTracing().isKafkaPropagation()) {
            return;
        }

        TraceContext currentCtx = TraceContextHolder.get();
        Headers headers = record.headers();

        if (currentCtx != null) {
            TraceContext childCtx = TraceContext.builder()
                    .traceId(currentCtx.getTraceId())
                    .spanId(TraceIdGenerator.generateSpanId())
                    .parentSpanId(currentCtx.getSpanId())
                    .requestId(currentCtx.getRequestId())
                    .sourceService(serviceName)
                    .sampled(currentCtx.isSampled())
                    .build();
            headers.add("traceparent",      childCtx.toTraceparent().getBytes(StandardCharsets.UTF_8));
            headers.add("x-request-id",     childCtx.getRequestId().getBytes(StandardCharsets.UTF_8));
            headers.add("x-source-service", serviceName.getBytes(StandardCharsets.UTF_8));
        } else {
            String traceId = TraceIdGenerator.generateTraceId();
            String spanId = TraceIdGenerator.generateSpanId();
            String traceparent = "00-" + traceId + "-" + spanId + "-01";
            headers.add("traceparent",      traceparent.getBytes(StandardCharsets.UTF_8));
            headers.add("x-request-id",     TraceIdGenerator.generateRequestId().getBytes(StandardCharsets.UTF_8));
            headers.add("x-source-service", serviceName.getBytes(StandardCharsets.UTF_8));
        }
    }
}
