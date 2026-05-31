package com.zync.chatservice.repository.cassandra;

import com.zync.chatservice.model.cassandra.CassandraMessage;
import org.springframework.data.cassandra.repository.CassandraRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Cassandra repository for chat messages.
 * Provides high-throughput read access for message history (partitioned by conversation_id).
 *
 * Active only in non-dev profile (Astra DB). In dev profile, only JPA/H2 is used.
 */
@Repository
public interface CassandraMessageRepository extends CassandraRepository<CassandraMessage, String> {

    /**
     * Fetch messages for a conversation, ordered by created_at DESC (clustering key).
     */
    List<CassandraMessage> findByConversationId(String conversationId);

    /**
     * Fetch a specific message by conversation + messageId.
     */
    List<CassandraMessage> findByConversationIdAndMessageId(String conversationId, String messageId);
}

