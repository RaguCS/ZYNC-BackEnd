package com.zync.chatservice.repository.cassandra;

import com.zync.chatservice.model.cassandra.CassandraReaction;
import org.springframework.data.cassandra.repository.CassandraRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Cassandra repository for message reactions.
 * Provides fast emoji aggregation per message (partitioned by message_id).
 *
 * Active only in non-dev profile (Astra DB).
 */
@Repository
public interface CassandraReactionRepository extends CassandraRepository<CassandraReaction, String> {

    List<CassandraReaction> findByMessageId(String messageId);

    void deleteByMessageIdAndUserIdAndEmoji(String messageId, String userId, String emoji);
}

