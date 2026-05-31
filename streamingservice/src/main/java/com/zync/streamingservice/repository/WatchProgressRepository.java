package com.zync.streamingservice.repository;

import com.zync.streamingservice.model.entity.WatchProgress;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WatchProgressRepository extends JpaRepository<WatchProgress, Long> {

    Optional<WatchProgress> findByUserIdAndMovieId(String userId, String movieId);

    List<WatchProgress> findByUserIdOrderByLastWatchedAtDesc(String userId, Pageable pageable);
}
