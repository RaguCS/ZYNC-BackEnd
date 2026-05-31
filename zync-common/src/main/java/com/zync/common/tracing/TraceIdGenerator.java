package com.zync.common.tracing;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Generates W3C-compliant trace identifiers.
 * <ul>
 *   <li>Trace ID — 128-bit hex (32 chars)</li>
 *   <li>Span ID  — 64-bit hex (16 chars)</li>
 *   <li>Request ID — UUID v4 (for business-level idempotency)</li>
 * </ul>
 */
public final class TraceIdGenerator {
    private TraceIdGenerator() {}

    public static String generateTraceId() {
        long hi = ThreadLocalRandom.current().nextLong();
        long lo = ThreadLocalRandom.current().nextLong();
        return String.format("%016x%016x", hi, lo);
    }

    public static String generateSpanId() {
        return String.format("%016x", ThreadLocalRandom.current().nextLong());
    }

    public static String generateRequestId() {
        return UUID.randomUUID().toString();
    }
}

