package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SearchConversationResult {
    private String id;
    private String type;
    private String title;
    private String avatarUrl;
    private int memberCount;
    private Instant lastActivityAt;
}

