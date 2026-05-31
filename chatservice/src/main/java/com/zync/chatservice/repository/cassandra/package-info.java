/**
 * Cassandra repositories for high-throughput time-series data.
 * Uses Astra DB (DataStax) in non-dev profiles.
 *
 * Entities stored here:
 *   - ChatMessage (partitioned by conversation_id, clustered by created_at)
 *   - ReadReceipt (partitioned by conversation_id + user_id)
 *   - MessageReaction (partitioned by message_id)
 *
 * Relational data (conversations, members, polls) stays in PostgreSQL via JPA.
 */
package com.zync.chatservice.repository.cassandra;

