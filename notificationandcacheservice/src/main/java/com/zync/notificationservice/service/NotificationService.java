package com.zync.notificationservice.service;

import com.zync.notificationservice.dto.event.UpdatePreferenceRequest;
import com.zync.notificationservice.dto.response.NotificationResponse;
import com.zync.notificationservice.dto.response.PreferenceResponse;
import com.zync.notificationservice.model.entity.NotificationPreference;
import com.zync.notificationservice.repository.NotificationPreferenceRepository;
import com.zync.notificationservice.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository           notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;

    public List<NotificationResponse> getNotifications(String userId) {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId)
            .stream()
            .map(n -> NotificationResponse.builder()
                .id(n.getId())
                .type(n.getType())
                .title(n.getTitle())
                .message(n.getMessage())
                .sourceUserId(n.getSourceUserId())
                .referenceId(n.getReferenceId())
                .read(n.isRead())
                .createdAt(n.getCreatedAt())
                .build())
            .toList();
    }

    public int getUnreadCount(String userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public void markAllRead(String userId) {
        int updated = notificationRepository.markAllReadForUser(userId);
        log.debug("Marked {} notifications as read for user={}", updated, userId);
    }

    public PreferenceResponse getPreferences(String userId) {
        NotificationPreference prefs = preferenceRepository.findByUserId(userId)
            .orElseGet(() -> defaultPrefs(userId));
        return toPreferenceResponse(prefs);
    }

    @Transactional
    public PreferenceResponse updatePreferences(String userId, UpdatePreferenceRequest req) {
        NotificationPreference prefs = preferenceRepository.findByUserId(userId)
            .orElseGet(() -> defaultPrefs(userId));

        if (req.getInAppEnabled() != null) prefs.setInAppEnabled(req.getInAppEnabled());
        if (req.getPushEnabled()  != null) prefs.setPushEnabled(req.getPushEnabled());
        if (req.getEmailEnabled() != null) prefs.setEmailEnabled(req.getEmailEnabled());
        prefs.setQuietHoursStart(req.getQuietHoursStart());
        prefs.setQuietHoursEnd(req.getQuietHoursEnd());
        prefs.setUpdatedAt(Instant.now());

        preferenceRepository.save(prefs);
        log.info("Preferences updated for user={}", userId);
        return toPreferenceResponse(prefs);
    }

    private PreferenceResponse toPreferenceResponse(NotificationPreference prefs) {
        return PreferenceResponse.builder()
            .inAppEnabled(prefs.isInAppEnabled())
            .pushEnabled(prefs.isPushEnabled())
            .emailEnabled(prefs.isEmailEnabled())
            .quietHoursStart(prefs.getQuietHoursStart())
            .quietHoursEnd(prefs.getQuietHoursEnd())
            .build();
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
