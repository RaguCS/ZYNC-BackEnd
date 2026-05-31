package com.zync.notificationservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.notificationservice.dto.event.UpdatePreferenceRequest;
import com.zync.notificationservice.dto.response.NotificationResponse;
import com.zync.notificationservice.dto.response.PreferenceResponse;
import com.zync.notificationservice.dto.response.UnreadCountResponse;
import com.zync.notificationservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST API for in-app notifications and user preferences.
 *
 * All endpoints require X-User-ID header (injected by Gateway from JWT).
 *
 * GET  /notifications              → list all notifications for the caller
 * GET  /notifications/unread-count → unread count badge
 * PATCH /notifications/read        → mark all as read
 * GET  /notifications/preferences  → get channel preferences
 * PUT  /notifications/preferences  → update channel preferences + quiet hours
 */
@Slf4j
@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> getNotifications(
            @RequestHeader("X-User-ID") String userId) {
        List<NotificationResponse> notifications = notificationService.getNotifications(userId);
        return ResponseEntity.ok(ApiResponse.ok(notifications, null));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<UnreadCountResponse>> getUnreadCount(
            @RequestHeader("X-User-ID") String userId) {
        int count = notificationService.getUnreadCount(userId);
        return ResponseEntity.ok(ApiResponse.ok(
            UnreadCountResponse.builder().unreadCount(count).build(), null));
    }

    @PatchMapping("/read")
    public ResponseEntity<ApiResponse<Void>> markAllRead(
            @RequestHeader("X-User-ID") String userId) {
        notificationService.markAllRead(userId);
        return ResponseEntity.ok(ApiResponse.ok(null, null));
    }

    @GetMapping("/preferences")
    public ResponseEntity<ApiResponse<PreferenceResponse>> getPreferences(
            @RequestHeader("X-User-ID") String userId) {
        PreferenceResponse prefs = notificationService.getPreferences(userId);
        return ResponseEntity.ok(ApiResponse.ok(prefs, null));
    }

    @PutMapping("/preferences")
    public ResponseEntity<ApiResponse<PreferenceResponse>> updatePreferences(
            @RequestHeader("X-User-ID") String userId,
            @RequestBody UpdatePreferenceRequest request) {
        PreferenceResponse updated = notificationService.updatePreferences(userId, request);
        return ResponseEntity.ok(ApiResponse.ok(updated, null));
    }
}
