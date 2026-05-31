package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ChannelDiscoverResponse {
    private String id;
    private String type;
    private String title;
    private String description;
    private String avatarUrl;
    private int memberCount;
    private boolean isJoined;
    private Instant createdAt;
}

