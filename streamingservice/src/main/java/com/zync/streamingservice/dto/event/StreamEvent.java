package com.zync.streamingservice.dto.event;

import com.zync.streamingservice.model.enums.StreamEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StreamEvent {
    private StreamEventType eventType;
    private String userId;
    private String movieId;
    private String tokenId;
    private String tier;
    private String partyId;
    private Instant occurredAt;
}
