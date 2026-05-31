package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ConversationInboxResponse {
    private String id;
    private String type;
    private String title;
    private String avatarUrl;
    private int memberCount;
    private LastMessage lastMessage;
    private int unreadCount;
    private Instant mutedUntil;
    private String notifications;
    private String lastReadMessageId;
    private Instant lastActivityAt;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class LastMessage {
        private String id;
        private String content;
        private String senderId;
        private String senderDisplayName;
        private String type;
        private Instant createdAt;
    }
}

