package com.zync.common.tracing;

import lombok.Builder;
import lombok.Getter;
import lombok.ToString;

/**
 * Immutable trace context that propagates across all communication channels.
 * <p>
 * The Trace ID never changes throughout a request's lifetime.
 * Only the Span ID changes at each hop (HTTP → gRPC → Kafka → etc.).
 */
@Getter @Builder @ToString
public class TraceContext {
    private final String traceId;
    private final String spanId;
    private final String parentSpanId;
    private final String requestId;
    private final String sourceService;
    private final boolean sampled;

    /** Serialize to W3C traceparent header format: 00-{traceId}-{spanId}-{flags} */
    public String toTraceparent() {
        return "00-" + traceId + "-" + spanId + "-" + (sampled ? "01" : "00");
    }

    /**
     * Parse a W3C traceparent header and create a child span.
     *
     * @param traceparent  the incoming header value (e.g., "00-abc...32chars-def...16chars-01")
     * @param requestId    the X-Request-ID header value
     * @param sourceService the X-Source-Service header value
     * @return a new TraceContext with a fresh spanId, or null if parsing fails
     */
    public static TraceContext fromTraceparent(String traceparent, String requestId, String sourceService) {
        if (traceparent == null || traceparent.isBlank()) return null;
        String[] parts = traceparent.split("-");
        if (parts.length != 4) return null;
        try {
            String traceId = parts[1];
            String parentSpanId = parts[2];
            boolean sampled = "01".equals(parts[3]);
            if (traceId.length() != 32 || parentSpanId.length() != 16) return null;
            return TraceContext.builder()
                    .traceId(traceId)
                    .spanId(TraceIdGenerator.generateSpanId())
                    .parentSpanId(parentSpanId)
                    .requestId(requestId)
                    .sourceService(sourceService)
                    .sampled(sampled)
                    .build();
        } catch (Exception e) {
            return null;
        }
    }
}

