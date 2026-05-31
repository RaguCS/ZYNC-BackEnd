package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.Message;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MessageRepository extends JpaRepository<Message, String> {

    List<Message> findByConversationIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            String conversationId, Pageable pageable);

    Optional<Message> findByIdAndConversationId(String id, String conversationId);

    @Query("SELECT m FROM Message m WHERE m.conversation.id = :convId " +
           "AND LOWER(m.content) LIKE LOWER(CONCAT('%', :q, '%')) " +
           "AND m.deletedAt IS NULL ORDER BY m.createdAt DESC")
    List<Message> searchInConversation(@Param("convId") String conversationId,
                                        @Param("q") String query,
                                        Pageable pageable);

    @Query("SELECT m FROM Message m JOIN ConversationMember cm " +
           "ON cm.conversation.id = m.conversation.id " +
           "WHERE cm.user.id = :userId AND LOWER(m.content) LIKE LOWER(CONCAT('%', :q, '%')) " +
           "AND m.deletedAt IS NULL ORDER BY m.createdAt DESC")
    List<Message> searchGlobal(@Param("userId") String userId,
                                @Param("q") String query,
                                Pageable pageable);

    Optional<Message> findTopByConversationIdOrderByCreatedAtDesc(String conversationId);
}

