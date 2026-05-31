package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SearchMessageResult {
    private String id;
    private String conversationId;
    private String conversationTitle;
    private MessageResponse.SenderInfo sender;
    private String content;
    private String highlight;
    private Instant createdAt;
}

