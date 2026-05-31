package com.zync.watchpartyservice.metrics;

import com.zync.watchpartyservice.service.PartySessionRegistry;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Exposes watch party operational metrics.
 *
 * Metrics:
 *   {@code party.active.sessions}  (Gauge) — STOMP sessions currently in a watch party
 *   {@code party.active.parties}   (Gauge) — distinct parties with at least one member connected
 */
@Component
@RequiredArgsConstructor
public class PartyMetrics {

    private final MeterRegistry registry;
    private final PartySessionRegistry sessionRegistry;

    @PostConstruct
    public void registerGauges() {
        Gauge.builder("party.active.sessions", sessionRegistry, PartySessionRegistry::size)
            .description("Number of WebSocket sessions currently in a watch party")
            .register(registry);

        Gauge.builder("party.active.parties", sessionRegistry, PartySessionRegistry::activePartyCount)
            .description("Number of distinct watch parties with at least one connected member")
            .register(registry);
    }
}
