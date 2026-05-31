package com.zync.userservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.common.dto.PaginatedResponse;
import com.zync.userservice.dto.request.UpdateProfileRequest;
import com.zync.userservice.dto.response.*;
import com.zync.userservice.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/users") @RequiredArgsConstructor
public class UserController {
    private final UserService userService;

    /** #6 — GET /users/me */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getMyProfile(HttpServletRequest request,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.ok(userService.getMyProfile(userId), requestId));
    }

    /** #7 — PATCH /users/me */
    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateMyProfile(HttpServletRequest request,
            @RequestBody UpdateProfileRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.ok(userService.updateMyProfile(userId, body), requestId));
    }

    /** #8 — GET /users/:userId */
    @GetMapping("/{userId}")
    public ResponseEntity<ApiResponse<UserPublicResponse>> getUserProfile(HttpServletRequest request,
            @PathVariable String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String currentUserId = (String) request.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.ok(userService.getUserProfile(currentUserId, userId), requestId));
    }

    /** #9 — GET /users/search */
    @GetMapping("/search")
    public ResponseEntity<PaginatedResponse<UserSearchResult>> searchUsers(HttpServletRequest request,
            @RequestParam String q, @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {
        String userId = (String) request.getAttribute("userId");
        List<UserSearchResult> results = userService.searchUsers(userId, q, limit);
        return ResponseEntity.ok(PaginatedResponse.of(results, cursor, limit, results.size() >= limit, null, null));
    }

    /** #10 — GET /users/me/devices — List all sessions */
    @GetMapping("/me/devices")
    public ResponseEntity<ApiResponse<List<DeviceResponse>>> getMyDevices(HttpServletRequest request,
            @RequestHeader("X-Device-ID") String deviceId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        List<DeviceResponse> data = userService.getMyDevices(userId, deviceId);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }
}
