package com.zync.chatservice.dto.request;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ConversationSettingsRequest {
    private Instant mutedUntil;
    private String notifications; // ALL | MENTIONS | NONE
    private Integer disappearingAfter;
}

