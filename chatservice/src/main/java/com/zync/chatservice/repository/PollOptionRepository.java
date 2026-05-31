package com.zync.chatservice.repository;

import com.zync.chatservice.model.entity.PollOption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PollOptionRepository extends JpaRepository<PollOption, String> {

    List<PollOption> findByPollIdOrderByPositionAsc(String pollId);
}

