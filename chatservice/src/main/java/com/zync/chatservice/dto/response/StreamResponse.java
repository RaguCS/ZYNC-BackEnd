package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StreamResponse {
    private String streamId;
    private String channelId;
    private Instant startedAt;
    private String status;
}

