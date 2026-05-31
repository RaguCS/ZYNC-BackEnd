package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ConversationResponse {
    private String id;
    private String type;
    private String title;
    private String description;
    private String avatarUrl;
    private boolean isPublic;
    private Integer disappearingAfter;
    private int memberCount;
    private String createdBy;
    private Instant createdAt;
    private Instant updatedAt;
}

