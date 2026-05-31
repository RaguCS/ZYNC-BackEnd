package com.zync.watchpartyservice.dto.response;

import com.zync.watchpartyservice.model.enums.SyncEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Outbound STOMP broadcast to /topic/party/{partyId} or /user/queue/party.
 * serverTimeMs is epoch millis — clients subtract their local time to compute
 * clock drift and adjust playback start accordingly.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SyncEvent {
    private SyncEventType eventType;
    private String partyId;
    private String triggeredBy;   // userId who caused the event
    private long positionSecs;
    private long serverTimeMs;    // System.currentTimeMillis() at broadcast time
    private String status;        // PartyStatus after the event
    private String extraData;     // COUNTDOWN → "3"/"2"/"1"; HOST_CHANGED → new host userId
}
