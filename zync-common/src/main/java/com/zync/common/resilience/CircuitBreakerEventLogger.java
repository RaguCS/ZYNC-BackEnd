package com.zync.common.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.event.*;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

/**
 * Logs circuit breaker state transitions and key events.
 *
 * Automatically discovers ALL circuit breaker instances registered in the
 * application (via Resilience4j auto-config) and subscribes to their event streams.
 *
 * Logged events:
 *   - STATE_TRANSITION: CLOSED→OPEN, OPEN→HALF_OPEN, HALF_OPEN→CLOSED (critical)
 *   - ERROR: every recorded failure (debug — can be noisy)
 *   - SLOW_CALL_RATE_EXCEEDED: when slow call threshold is breached
 *   - FAILURE_RATE_EXCEEDED: when failure rate threshold is breached
 *   - SUCCESS: only in HALF_OPEN state (recovery probe)
 *
 * Conditional: only loads if resilience4j-circuitbreaker is on the classpath.
 */
@Component
@ConditionalOnClass(CircuitBreakerRegistry.class)
public class CircuitBreakerEventLogger {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerEventLogger.class);

    private final CircuitBreakerRegistry registry;

    public CircuitBreakerEventLogger(CircuitBreakerRegistry registry) {
        this.registry = registry;
    }

    @PostConstruct
    public void registerEventConsumers() {
        registry.getAllCircuitBreakers().forEach(this::attachListeners);

        // Also listen for dynamically-created circuit breakers
        registry.getEventPublisher()
                .onEntryAdded(event -> attachListeners(event.getAddedEntry()));

        log.info("CircuitBreakerEventLogger registered for {} circuit breaker(s): {}",
                registry.getAllCircuitBreakers().size(),
                registry.getAllCircuitBreakers().stream()
                        .map(CircuitBreaker::getName)
                        .toList());
    }

    private void attachListeners(CircuitBreaker cb) {
        String name = cb.getName();

        cb.getEventPublisher()

                // ── STATE TRANSITIONS — the most important events ──
                .onStateTransition(event -> log.warn(
                        "[CB] CIRCUIT BREAKER [{}] state transition: {} -> {} (reason: {})",
                        name,
                        event.getStateTransition().getFromState(),
                        event.getStateTransition().getToState(),
                        describeTransition(event.getStateTransition())))

                // ── FAILURE RATE EXCEEDED — circuit is about to open ──
                .onFailureRateExceeded(event -> log.error(
                        "[CB] CIRCUIT BREAKER [{}] failure rate exceeded threshold: {}",
                        name,
                        event.getEventType()))

                // ── SLOW CALL RATE EXCEEDED ──
                .onSlowCallRateExceeded(event -> log.warn(
                        "[CB] CIRCUIT BREAKER [{}] slow call rate exceeded threshold",
                        name))

                // ── INDIVIDUAL ERRORS — debug level (can be noisy under load) ──
                .onError(event -> log.debug(
                        "[CB] CIRCUIT BREAKER [{}] recorded error: {} (duration: {}ms)",
                        name,
                        event.getThrowable().getClass().getSimpleName(),
                        event.getElapsedDuration().toMillis()))

                // ── SUCCESS events — only interesting during HALF_OPEN recovery probes ──
                .onSuccess(event -> {
                    if (cb.getState() == CircuitBreaker.State.HALF_OPEN) {
                        log.info("[CB] CIRCUIT BREAKER [{}] recovery probe succeeded (duration: {}ms)",
                                name, event.getElapsedDuration().toMillis());
                    }
                })

                // ── CALL NOT PERMITTED — circuit is OPEN, request rejected immediately ──
                .onCallNotPermitted(event -> log.warn(
                        "[CB] CIRCUIT BREAKER [{}] call not permitted -- circuit is OPEN, returning fallback",
                        name));

        log.debug("Attached event listeners to circuit breaker: {}", name);
    }

    private String describeTransition(CircuitBreaker.StateTransition transition) {
        return switch (transition) {
            case CLOSED_TO_OPEN -> "failure rate or slow call rate exceeded threshold";
            case OPEN_TO_HALF_OPEN -> "wait duration elapsed, probing with limited calls";
            case HALF_OPEN_TO_CLOSED -> "recovery probes succeeded, circuit restored";
            case HALF_OPEN_TO_OPEN -> "recovery probes failed, circuit re-opened";
            case CLOSED_TO_DISABLED -> "circuit breaker manually disabled";
            case CLOSED_TO_FORCED_OPEN -> "circuit breaker force-opened (manual)";
            default -> transition.toString();
        };
    }
}

