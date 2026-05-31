package com.zync.watchpartyservice.dto.event;

import com.zync.watchpartyservice.model.enums.PartyEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartyEvent {
    private PartyEventType eventType;
    private String partyId;
    private String hostUserId;
    private String movieId;
    /** Populated only for PARTY_INVITE_SENT — the user being invited. */
    private String invitedUserId;
    private Instant occurredAt;
}
