package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.MessageReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MessageReceiptRepository extends JpaRepository<MessageReceipt, String> {

    Optional<MessageReceipt> findByMessageIdAndUserId(String messageId, String userId);
}

