package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.Poll;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PollRepository extends JpaRepository<Poll, String> {

    Optional<Poll> findByMessageId(String messageId);
}

