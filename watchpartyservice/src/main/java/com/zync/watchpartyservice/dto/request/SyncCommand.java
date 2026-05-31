package com.zync.watchpartyservice.dto.request;

import lombok.Data;

/**
 * Inbound STOMP payload from client.
 * Sent to: /app/party/{partyId}/play|pause|seek
 */
@Data
public class SyncCommand {
    private String userId;        // who is issuing the command (host only for play/pause/seek)
    private long positionSecs;    // current position; required for SEEK, snapshot for PLAY/PAUSE
}
