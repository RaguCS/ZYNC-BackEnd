package com.zync.movieservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.movieservice.dto.response.AdminUserSummary;
import com.zync.movieservice.service.AdminMovieService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// Guarded by AdminAuthInterceptor
@RestController
@RequestMapping("/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminMovieService adminMovieService;

    // Returns users who have rated movies with activity stats.
    // Full user profiles require User Service gRPC — to be wired in Phase 3.5.
    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminUserSummary>>> getUserActivity(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        return ResponseEntity.ok(
            ApiResponse.ok(adminMovieService.getUserActivity(page, size), requestId)
        );
    }

    // TODO Phase 3.5: forward to User Service via gRPC (UpdateUserStatus RPC)
    @PatchMapping("/{userId}/status")
    public ResponseEntity<ApiResponse<Map<String, String>>> updateUserStatus(
        @PathVariable String userId,
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        Map<String, String> response = Map.of(
            "message", "User status management is handled by User Service. Wire via gRPC in Phase 3.5.",
            "userId", userId
        );
        return ResponseEntity.ok(ApiResponse.ok(response, requestId));
    }
}
