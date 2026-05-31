package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MessageResponse {
    private String id;
    private String conversationId;
    private SenderInfo sender;
    private String type;
    private String content;
    private List<String> mentions;
    private String replyTo;
    private String forwardedFrom;
    private boolean viewOnce;
    private Integer maxViews;
    private String status;
    private Map<String, Integer> reactions;
    private boolean isPinned;
    private Instant disappearsAt;
    private Instant editedAt;
    private Instant deletedAt;
    private Instant createdAt;
    private Map<String, Object> metadata;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class SenderInfo {
        private String id;
        private String username;
        private String displayName;
        private String avatarUrl;
    }
}

