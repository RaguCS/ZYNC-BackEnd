package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.PollVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PollVoteRepository extends JpaRepository<PollVote, String> {

    List<PollVote> findByPollIdAndUserId(String pollId, String userId);

    boolean existsByPollIdAndUserId(String pollId, String userId);

    void deleteByPollIdAndUserId(String pollId, String userId);
}

