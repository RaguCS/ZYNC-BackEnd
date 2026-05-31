package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.ConversationMember;
import com.zync.chatservice.model.enums.MemberRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationMemberRepository extends JpaRepository<ConversationMember, String> {

    Optional<ConversationMember> findByConversationIdAndUserId(String conversationId, String userId);

    List<ConversationMember> findByConversationId(String conversationId);

    List<ConversationMember> findByUserId(String userId);

    boolean existsByConversationIdAndUserId(String conversationId, String userId);

    Optional<ConversationMember> findByConversationIdAndUserIdAndRole(
            String conversationId, String userId, MemberRole role);

    int countByConversationId(String conversationId);
}

