package com.zync.chatservice.dto.event;

import com.zync.chatservice.model.enums.ChatEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * Kafka event payload published by Chat Service.
 * Serialized to JSON and sent to chat.messages / chat.mentions topics.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatEvent {

    private ChatEventType eventType;
    private String conversationId;
    private String messageId;
    private String userId;
    private String username;
    private Instant occurredAt;

    /** Extra context — e.g. emoji for reactions, mentionedUserIds for mentions, pollId for polls */
    private Map<String, Object> metadata;
}

