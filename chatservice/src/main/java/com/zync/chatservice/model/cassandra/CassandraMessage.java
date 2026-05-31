package com.zync.chatservice.model.cassandra;

import lombok.*;
import org.springframework.data.cassandra.core.cql.Ordering;
import org.springframework.data.cassandra.core.cql.PrimaryKeyType;
import org.springframework.data.cassandra.core.mapping.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cassandra entity for chat messages — high-throughput time-series storage.
 *
 * Table: chat_messages
 * Partition key: conversation_id (all messages for a conversation co-located)
 * Clustering key: created_at DESC (newest messages first)
 *
 * This is the read-optimized copy. PostgreSQL Message entity is the source of truth.
 */
@Table("chat_messages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CassandraMessage {

    @PrimaryKeyColumn(name = "conversation_id", ordinal = 0, type = PrimaryKeyType.PARTITIONED)
    private String conversationId;

    @PrimaryKeyColumn(name = "created_at", ordinal = 1, type = PrimaryKeyType.CLUSTERED, ordering = Ordering.DESCENDING)
    private Instant createdAt;

    @Column("message_id")
    private String messageId;

    @Column("sender_id")
    private String senderId;

    @Column("sender_username")
    private String senderUsername;

    @Column("sender_display_name")
    private String senderDisplayName;

    @Column("sender_avatar_url")
    private String senderAvatarUrl;

    @Column("type")
    private String type;

    @Column("content")
    private String content;

    @Column("mentions")
    private List<String> mentions;

    @Column("reply_to_message_id")
    private String replyToMessageId;

    @Column("forwarded_from_message_id")
    private String forwardedFromMessageId;

    @Column("view_once")
    private boolean viewOnce;

    @Column("max_views")
    private Integer maxViews;

    @Column("is_pinned")
    private boolean isPinned;

    @Column("status")
    private String status;

    @Column("disappears_at")
    private Instant disappearsAt;

    @Column("edited_at")
    private Instant editedAt;

    @Column("deleted_at")
    private Instant deletedAt;
}

