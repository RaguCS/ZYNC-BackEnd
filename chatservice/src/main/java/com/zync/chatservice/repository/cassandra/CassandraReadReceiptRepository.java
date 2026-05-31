package com.zync.chatservice.repository.cassandra;

import com.zync.chatservice.model.cassandra.CassandraReadReceipt;
import org.springframework.data.cassandra.repository.CassandraRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Cassandra repository for read receipts.
 * Provides fast per-user receipt lookups (partitioned by conversation_id + user_id).
 *
 * Active only in non-dev profile (Astra DB).
 */
@Repository
public interface CassandraReadReceiptRepository extends CassandraRepository<CassandraReadReceipt, String> {

    List<CassandraReadReceipt> findByConversationIdAndUserId(String conversationId, String userId);
}

