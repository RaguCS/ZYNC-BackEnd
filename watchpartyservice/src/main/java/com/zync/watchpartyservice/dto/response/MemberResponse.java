package com.zync.watchpartyservice.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class MemberResponse {
    private String userId;
    private Instant joinedAt;
    private boolean host;
}
