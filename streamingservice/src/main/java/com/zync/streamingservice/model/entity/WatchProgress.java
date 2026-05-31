package com.zync.streamingservice.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(
    name = "watch_progress",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "movie_id"}),
    indexes = @Index(name = "idx_watch_progress_user_activity", columnList = "user_id, last_watched_at DESC")
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "movie_id", nullable = false, length = 64)
    private String movieId;

    @Column(name = "progress_secs", nullable = false)
    @Builder.Default
    private int progressSecs = 0;

    @Column(name = "duration_secs", nullable = false)
    @Builder.Default
    private int durationSecs = 0;

    @Column(name = "completed", nullable = false)
    @Builder.Default
    private boolean completed = false;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "last_watched_at", nullable = false)
    @Builder.Default
    private Instant lastWatchedAt = Instant.now();
}
