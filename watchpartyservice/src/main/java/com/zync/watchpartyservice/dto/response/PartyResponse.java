package com.zync.watchpartyservice.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
@Builder
public class PartyResponse {
    private String partyId;
    private String movieId;
    private String hostUserId;
    private String status;
    private int maxMembers;
    private int memberCount;
    private long currentPositionSecs;
    private List<MemberResponse> members;
    private Instant createdAt;
    private Instant expiresAt;
}
