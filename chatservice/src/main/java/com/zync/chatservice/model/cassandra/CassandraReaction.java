package com.zync.chatservice.model.cassandra;

import lombok.*;
import org.springframework.data.cassandra.core.cql.Ordering;
import org.springframework.data.cassandra.core.cql.PrimaryKeyType;
import org.springframework.data.cassandra.core.mapping.*;

import java.time.Instant;

/**
 * Cassandra entity for message reactions — fast emoji aggregation per message.
 *
 * Table: chat_reactions
 * Partition key: message_id (all reactions for a message co-located)
 * Clustering key: user_id + emoji (unique reaction per user per emoji)
 */
@Table("chat_reactions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CassandraReaction {

    @PrimaryKeyColumn(name = "message_id", ordinal = 0, type = PrimaryKeyType.PARTITIONED)
    private String messageId;

    @PrimaryKeyColumn(name = "user_id", ordinal = 1, type = PrimaryKeyType.CLUSTERED)
    private String userId;

    @PrimaryKeyColumn(name = "emoji", ordinal = 2, type = PrimaryKeyType.CLUSTERED)
    private String emoji;

    @Column("user_display_name")
    private String userDisplayName;

    @Column("created_at")
    private Instant createdAt;
}

