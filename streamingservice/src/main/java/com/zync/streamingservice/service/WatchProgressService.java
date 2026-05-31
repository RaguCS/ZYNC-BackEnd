package com.zync.streamingservice.service;

import com.zync.streamingservice.dto.request.UpdateProgressRequest;
import com.zync.streamingservice.dto.response.WatchProgressResponse;
import com.zync.streamingservice.model.entity.WatchProgress;
import com.zync.streamingservice.repository.WatchProgressRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class WatchProgressService {

    private static final String PROGRESS_KEY_PREFIX = "stream:progress:";
    private static final long   PROGRESS_TTL_DAYS   = 90;

    private final WatchProgressRepository progressRepository;
    private final StringRedisTemplate redisTemplate;

    @Transactional(readOnly = true)
    public WatchProgressResponse getProgress(String userId, String movieId) {
        return progressRepository.findByUserIdAndMovieId(userId, movieId)
            .map(WatchProgressResponse::from)
            .orElse(WatchProgressResponse.builder()
                .movieId(movieId)
                .progressSecs(0)
                .durationSecs(0)
                .completed(false)
                .lastWatchedAt(null)
                .build());
    }

    @Transactional
    public WatchProgressResponse updateProgress(String userId, String movieId,
                                                UpdateProgressRequest req) {
        WatchProgress progress = progressRepository.findByUserIdAndMovieId(userId, movieId)
            .orElseGet(() -> WatchProgress.builder()
                .userId(userId)
                .movieId(movieId)
                .build());

        int progressSecs = req.getProgressSecs();
        int durationSecs = req.getDurationSecs() != null ? req.getDurationSecs() : progress.getDurationSecs();

        boolean isCompleted = durationSecs > 0 && progressSecs >= (durationSecs * 0.95);

        progress.setProgressSecs(progressSecs);
        progress.setDurationSecs(durationSecs);
        progress.setLastWatchedAt(Instant.now());
        if (isCompleted && !progress.isCompleted()) {
            progress.setCompleted(true);
            progress.setCompletedAt(Instant.now());
        }

        progress = progressRepository.save(progress);
        cacheProgressInRedis(userId, movieId, progressSecs, durationSecs);

        return WatchProgressResponse.from(progress);
    }

    private void cacheProgressInRedis(String userId, String movieId, int progressSecs, int durationSecs) {
        try {
            String key = PROGRESS_KEY_PREFIX + userId + ":" + movieId;
            redisTemplate.opsForHash().putAll(key, Map.of(
                "position",   String.valueOf(progressSecs),
                "duration",   String.valueOf(durationSecs),
                "updatedAt",  String.valueOf(Instant.now().getEpochSecond())
            ));
            redisTemplate.expire(key, PROGRESS_TTL_DAYS, TimeUnit.DAYS);
        } catch (Exception e) {
            log.warn("Redis progress cache write failed for user={} movie={}: {}", userId, movieId, e.getMessage());
        }
    }
}
