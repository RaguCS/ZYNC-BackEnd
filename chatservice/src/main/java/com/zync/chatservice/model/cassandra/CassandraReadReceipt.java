package com.zync.chatservice.model.cassandra;

import lombok.*;
import org.springframework.data.cassandra.core.cql.PrimaryKeyType;
import org.springframework.data.cassandra.core.mapping.*;

import java.time.Instant;

/**
 * Cassandra entity for read receipts — tracks which messages each user has read.
 *
 * Table: chat_read_receipts
 * Partition key: conversation_id + user_id (receipts per user per conversation)
 * Clustering key: message_id
 */
@Table("chat_read_receipts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CassandraReadReceipt {

    @PrimaryKeyColumn(name = "conversation_id", ordinal = 0, type = PrimaryKeyType.PARTITIONED)
    private String conversationId;

    @PrimaryKeyColumn(name = "user_id", ordinal = 1, type = PrimaryKeyType.PARTITIONED)
    private String userId;

    @PrimaryKeyColumn(name = "message_id", ordinal = 2, type = PrimaryKeyType.CLUSTERED)
    private String messageId;

    @Column("status")
    private String status;

    @Column("read_at")
    private Instant readAt;
}

