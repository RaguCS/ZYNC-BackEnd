package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.Conversation;
import com.zync.chatservice.model.enums.ConversationType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, String> {

    @Query("SELECT c FROM Conversation c JOIN ConversationMember cm ON cm.conversation.id = c.id " +
           "WHERE cm.user.id = :userId AND cm.archived = :archived ORDER BY c.lastActivityAt DESC")
    List<Conversation> findUserConversations(@Param("userId") String userId,
                                              @Param("archived") boolean archived,
                                              Pageable pageable);

    List<Conversation> findByIsPublicTrueAndType(ConversationType type, Pageable pageable);

    @Query("SELECT c FROM Conversation c WHERE c.isPublic = true AND c.type = 'CHANNEL' " +
           "AND (LOWER(c.title) LIKE LOWER(CONCAT('%', :q, '%')) " +
           "OR LOWER(c.description) LIKE LOWER(CONCAT('%', :q, '%')))")
    List<Conversation> discoverChannels(@Param("q") String query, Pageable pageable);

    @Query("SELECT c FROM Conversation c JOIN ConversationMember cm ON cm.conversation.id = c.id " +
           "WHERE cm.user.id = :userId AND LOWER(c.title) LIKE LOWER(CONCAT('%', :q, '%'))")
    List<Conversation> searchUserConversations(@Param("userId") String userId,
                                                @Param("q") String query,
                                                Pageable pageable);
}

