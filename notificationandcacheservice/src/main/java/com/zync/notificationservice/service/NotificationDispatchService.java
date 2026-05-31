package com.zync.notificationservice.service;

import com.zync.notificationservice.model.entity.Notification;
import com.zync.notificationservice.model.entity.NotificationPreference;
import com.zync.notificationservice.model.enums.NotificationType;
import com.zync.notificationservice.repository.NotificationPreferenceRepository;
import com.zync.notificationservice.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationDispatchService {

    private final NotificationRepository     notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final PushNotificationChannel    pushChannel;
    private final EmailNotificationChannel   emailChannel;

    @Value("${notification.in-app.enabled:true}")
    private boolean inAppEnabled;

    /**
     * Dispatch a notification to all enabled channels for the given user.
     * In-app is always saved (unless preference opt-out).
     * Push and email are suppressed during quiet hours.
     */
    @Transactional
    public void dispatch(String userId,
                         NotificationType type,
                         String title,
                         String message,
                         String sourceEventType,
                         String sourceUserId,
                         String referenceId) {
        NotificationPreference prefs = preferenceRepository.findByUserId(userId)
            .orElseGet(() -> defaultPrefs(userId));

        // In-app: always save regardless of quiet hours
        if (inAppEnabled && prefs.isInAppEnabled()) {
            Notification notification = Notification.builder()
                .userId(userId)
                .type(type)
                .title(title)
                .message(message)
                .sourceEventType(sourceEventType)
                .sourceUserId(sourceUserId)
                .referenceId(referenceId)
                .createdAt(Instant.now())
                .build();
            notificationRepository.save(notification);
            log.debug("In-app saved: user={} type={}", userId, type);
        }

        boolean quietNow = isQuietHours(prefs);

        if (!quietNow && prefs.isPushEnabled()) {
            pushChannel.send(userId, title, message);
        }
        if (!quietNow && prefs.isEmailEnabled()) {
            emailChannel.send(userId, title, message);
        }

        if (quietNow) {
            log.debug("Quiet hours active for user={} — push/email suppressed", userId);
        }
    }

    /**
     * Returns true if the current UTC time falls within the user's quiet window.
     * Handles midnight-spanning windows (e.g., 22:00–06:00).
     */
    private boolean isQuietHours(NotificationPreference prefs) {
        if (prefs.getQuietHoursStart() == null || prefs.getQuietHoursEnd() == null) return false;
        try {
            LocalTime now   = LocalTime.now(ZoneOffset.UTC);
            LocalTime start = LocalTime.parse(prefs.getQuietHoursStart());
            LocalTime end   = LocalTime.parse(prefs.getQuietHoursEnd());

            if (start.isBefore(end)) {
                return !now.isBefore(start) && now.isBefore(end);
            } else {
                // midnight-spanning: e.g., 22:00 → 06:00
                return !now.isBefore(start) || now.isBefore(end);
            }
        } catch (Exception e) {
            log.warn("Invalid quiet hours format for user — ignoring: {}", e.getMessage());
            return false;
        }
    }

    private NotificationPreference defaultPrefs(String userId) {
        return NotificationPreference.builder()
            .userId(userId)
            .inAppEnabled(true)
            .pushEnabled(false)
            .emailEnabled(false)
            .build();
    }
}
