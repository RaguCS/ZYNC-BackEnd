package com.zync.streamingservice.dto.response;

import com.zync.streamingservice.model.entity.WatchProgress;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@Builder
public class WatchProgressResponse {
    private String movieId;
    private int progressSecs;
    private int durationSecs;
    private boolean completed;
    private Instant completedAt;
    private Instant lastWatchedAt;

    public static WatchProgressResponse from(WatchProgress wp) {
        return WatchProgressResponse.builder()
            .movieId(wp.getMovieId())
            .progressSecs(wp.getProgressSecs())
            .durationSecs(wp.getDurationSecs())
            .completed(wp.isCompleted())
            .completedAt(wp.getCompletedAt())
            .lastWatchedAt(wp.getLastWatchedAt())
            .build();
    }
}
