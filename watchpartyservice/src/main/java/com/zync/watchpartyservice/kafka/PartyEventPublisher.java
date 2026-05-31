package com.zync.watchpartyservice.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.kafka.KafkaTracePropagator;
import com.zync.watchpartyservice.dto.event.PartyEvent;
import com.zync.watchpartyservice.model.enums.PartyEventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class PartyEventPublisher {

    private static final String TOPIC = "party.events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTracePropagator kafkaTracePropagator;
    private final FeatureFlags featureFlags;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Async
    public void publishPartyStarted(String partyId, String hostUserId, String movieId) {
        publish(PartyEvent.builder()
            .eventType(PartyEventType.PARTY_STARTED)
            .partyId(partyId)
            .hostUserId(hostUserId)
            .movieId(movieId)
            .occurredAt(Instant.now())
            .build());
    }

    @Async
    public void publishInvitesSent(String partyId, String hostUserId, String movieId,
                                   List<String> invitedUserIds) {
        for (String invitedUserId : invitedUserIds) {
            publish(PartyEvent.builder()
                .eventType(PartyEventType.PARTY_INVITE_SENT)
                .partyId(partyId)
                .hostUserId(hostUserId)
                .movieId(movieId)
                .invitedUserId(invitedUserId)
                .occurredAt(Instant.now())
                .build());
        }
    }

    @Async
    public void publishPartyEnded(String partyId, String hostUserId, String movieId) {
        publish(PartyEvent.builder()
            .eventType(PartyEventType.PARTY_ENDED)
            .partyId(partyId)
            .hostUserId(hostUserId)
            .movieId(movieId)
            .occurredAt(Instant.now())
            .build());
    }

    private void publish(PartyEvent event) {
        if (!featureFlags.isKafkaEnabled()) return;
        try {
            String json = objectMapper.writeValueAsString(event);
            ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, event.getPartyId(), json);
            kafkaTracePropagator.inject(record);
            kafkaTemplate.send(record).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish party event {} for party={}: {}",
                        event.getEventType(), event.getPartyId(), ex.getMessage());
                } else {
                    log.debug("Published party event {} for party={} → partition {}",
                        event.getEventType(), event.getPartyId(),
                        result.getRecordMetadata().partition());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize party event: {}", e.getMessage());
        }
    }
}
