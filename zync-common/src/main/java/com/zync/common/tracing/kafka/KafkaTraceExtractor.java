package com.zync.common.tracing.kafka;

import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.TraceContext;
import com.zync.common.tracing.TraceContextHolder;
import com.zync.common.tracing.TraceIdGenerator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Extracts trace context from Kafka record headers on the consumer side.
 * <p>
 * When {@code zync.features.tracing.kafka-propagation=false}, this becomes a no-op
 * (no MDC populated, no trace context set).
 *
 * <pre>
 * {@code @KafkaListener}(topics = "chat.messages")
 * public void onMessage(ConsumerRecord&lt;String, String&gt; record) {
 *     kafkaTraceExtractor.extract(record);
 *     try {
 *         // ... process — all logs carry traceId, spanId, requestId
 *     } finally {
 *         kafkaTraceExtractor.cleanup();
 *     }
 * }
 * </pre>
 */
@Component
@ConditionalOnClass(name = "org.apache.kafka.clients.consumer.ConsumerRecord")
public class KafkaTraceExtractor {

    private static final Logger log = LoggerFactory.getLogger(KafkaTraceExtractor.class);

    @Value("${spring.application.name:unknown-service}")
    private String serviceName;

    private final FeatureFlags featureFlags;

    public KafkaTraceExtractor(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    public void extract(ConsumerRecord<?, ?> record) {
        // Feature flag: Kafka trace propagation disabled -> skip extraction
        if (!featureFlags.isTracingEnabled() || !featureFlags.getTracing().isKafkaPropagation()) {
            return;
        }

        String traceparent   = headerValue(record, "traceparent");
        String requestId     = headerValue(record, "x-request-id");
        String sourceService = headerValue(record, "x-source-service");
        if (requestId == null) requestId = TraceIdGenerator.generateRequestId();
        if (sourceService == null) sourceService = "unknown";

        TraceContext ctx = traceparent != null
                ? TraceContext.fromTraceparent(traceparent, requestId, sourceService)
                : null;
        if (ctx == null) {
            ctx = TraceContext.builder()
                    .traceId(TraceIdGenerator.generateTraceId())
                    .spanId(TraceIdGenerator.generateSpanId())
                    .parentSpanId(null)
                    .requestId(requestId)
                    .sourceService(sourceService)
                    .sampled(true)
                    .build();
        }

        TraceContextHolder.set(ctx);
        MDC.put("traceId",       ctx.getTraceId());
        MDC.put("spanId",        ctx.getSpanId());
        MDC.put("parentSpanId",  ctx.getParentSpanId() != null ? ctx.getParentSpanId() : "root");
        MDC.put("requestId",     ctx.getRequestId());
        MDC.put("service",       serviceName);
        MDC.put("sourceService", ctx.getSourceService());

        log.info("-> Kafka consume topic={} partition={} offset={} from={}",
                record.topic(), record.partition(), record.offset(), sourceService);
    }

    public void cleanup() {
        MDC.clear();
        TraceContextHolder.clear();
    }

    private String headerValue(ConsumerRecord<?, ?> record, String key) {
        Header header = record.headers().lastHeader(key);
        if (header != null && header.value() != null) {
            return new String(header.value(), StandardCharsets.UTF_8);
        }
        return null;
    }
}
