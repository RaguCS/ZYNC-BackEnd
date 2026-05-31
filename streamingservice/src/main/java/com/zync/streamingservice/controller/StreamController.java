package com.zync.streamingservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.streamingservice.dto.request.UpdateProgressRequest;
import com.zync.streamingservice.dto.response.StreamTokenResponse;
import com.zync.streamingservice.dto.response.WatchProgressResponse;
import com.zync.streamingservice.service.StreamTokenService;
import com.zync.streamingservice.service.WatchProgressService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/stream")
@RequiredArgsConstructor
public class StreamController {

    private final StreamTokenService tokenService;
    private final WatchProgressService progressService;

    /**
     * Issue a signed stream token for a movie.
     * Called by authenticated clients before playback begins.
     * Token stored in Redis (4h TTL) and logged to PostgreSQL for audit.
     */
    @PostMapping("/{movieId}/token")
    public ResponseEntity<ApiResponse<StreamTokenResponse>> issueToken(
            @PathVariable String movieId,
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-User-Tier", defaultValue = "FREE") String tier,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        StreamTokenResponse response = tokenService.issueToken(userId, movieId, tier, null);
        return ResponseEntity.ok(ApiResponse.ok(response, requestId));
    }

    /**
     * Nginx auth_request endpoint — validates a stream token from the query string.
     * Returns 200 if the token is valid, 401 if not.
     * Nginx reads X-Auth-* response headers to pass context to the upstream.
     */
    @GetMapping("/validate")
    public ResponseEntity<Void> validateToken(
            @RequestParam(required = false) String token,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        String tokenId = token;
        if (tokenId == null || tokenId.isBlank()) {
            if (authorization != null && authorization.startsWith("Bearer ")) {
                tokenId = authorization.substring(7).trim();
            }
        }
        if (tokenId == null || tokenId.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Map<String, String> data = tokenService.validateToken(tokenId);
        if (data.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok()
            .header("X-Auth-User-Id", data.get("userId"))
            .header("X-Auth-Movie-Id", data.get("movieId"))
            .header("X-Auth-Tier",     data.get("tier"))
            .build();
    }

    /**
     * Fetch the current user's watch progress for a movie.
     * Returns position 0 with completed=false if no progress record exists yet.
     */
    @GetMapping("/{movieId}/progress")
    public ResponseEntity<ApiResponse<WatchProgressResponse>> getProgress(
            @PathVariable String movieId,
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        WatchProgressResponse response = progressService.getProgress(userId, movieId);
        return ResponseEntity.ok(ApiResponse.ok(response, requestId));
    }

    /**
     * Update watch progress — called every 30s by the player.
     * Writes to both Redis (fast cache) and PostgreSQL (durable).
     * Auto-marks completed when progress >= 95% of duration.
     */
    @PatchMapping("/{movieId}/progress")
    public ResponseEntity<ApiResponse<WatchProgressResponse>> updateProgress(
            @PathVariable String movieId,
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId,
            @Valid @RequestBody UpdateProgressRequest request) {

        WatchProgressResponse response = progressService.updateProgress(userId, movieId, request);
        return ResponseEntity.ok(ApiResponse.ok(response, requestId));
    }
}
