package com.zync.common.tracing;

/**
 * Thread-local holder for the current trace context.
 * Set by TracingFilter (HTTP), TraceServerInterceptor (gRPC),
 * KafkaTraceExtractor (Kafka), and WebSocketTraceInterceptor (STOMP).
 */
public final class TraceContextHolder {
    private static final ThreadLocal<TraceContext> CONTEXT = new ThreadLocal<>();
    private TraceContextHolder() {}
    public static void set(TraceContext context) { CONTEXT.set(context); }
    public static TraceContext get() { return CONTEXT.get(); }
    public static void clear() { CONTEXT.remove(); }
}

