package com.zync.streamingservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.streamingservice.service.TranscodingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/admin/stream")
@RequiredArgsConstructor
public class AdminStreamController {

    private final TranscodingService transcodingService;

    /**
     * Manually trigger FFmpeg transcoding for a movie.
     * Protected by AdminAuthInterceptor (X-User-Role: ADMIN required).
     *
     * Prerequisites:
     *   1. brew install ffmpeg
     *   2. ~/zync-media/videos/{movieId}/source.mp4 must exist
     *
     * Returns 202 Accepted immediately — transcoding runs in background.
     * Monitor progress in: ~/zync-media/logs/transcode-{movieId}.log
     */
    @PostMapping("/{movieId}/transcode")
    public ResponseEntity<ApiResponse<Map<String, String>>> triggerTranscode(
            @PathVariable String movieId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        if (movieId.isBlank() || !movieId.startsWith("mov_")) {
            return ResponseEntity.badRequest()
                .body(ApiResponse.ok(Map.of(
                    "status", "rejected",
                    "reason", "movieId must start with 'mov_'"
                ), requestId));
        }

        if (transcodingService.isTranscoding(movieId)) {
            return ResponseEntity.status(409)
                .body(ApiResponse.ok(Map.of(
                    "status",  "conflict",
                    "movieId", movieId,
                    "reason",  "Transcoding already in progress for this movie"
                ), requestId));
        }

        if (!transcodingService.sourceExists(movieId)) {
            return ResponseEntity.status(404)
                .body(ApiResponse.ok(Map.of(
                    "status",  "not_found",
                    "movieId", movieId,
                    "reason",  "Source video not found at ~/zync-media/videos/" + movieId + "/source.mp4"
                ), requestId));
        }

        log.info("Admin triggered transcoding for movie={}", movieId);
        transcodingService.startTranscoding(movieId);

        return ResponseEntity.accepted()
            .body(ApiResponse.ok(Map.of(
                "status",  "started",
                "movieId", movieId,
                "log",     "~/zync-media/logs/transcode-" + movieId + ".log"
            ), requestId));
    }

    /**
     * Check transcoding status for a movie.
     */
    @GetMapping("/{movieId}/transcode/status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTranscodeStatus(
            @PathVariable String movieId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        boolean inProgress  = transcodingService.isTranscoding(movieId);
        boolean sourceReady = transcodingService.sourceExists(movieId);

        return ResponseEntity.ok(ApiResponse.ok(Map.of(
            "movieId",     movieId,
            "inProgress",  inProgress,
            "sourceReady", sourceReady
        ), requestId));
    }
}
