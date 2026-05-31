package com.zync.notificationservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Push notification channel — logs the dispatch.
 * Replace the body of send() with FCM/APNs calls when ready.
 */
@Slf4j
@Component
public class PushNotificationChannel {

    @Value("${notification.push.enabled:false}")
    private boolean enabled;

    public void send(String userId, String title, String message) {
        if (!enabled) return;
        // TODO: replace with FCM HTTP v1 call
        log.info("[PUSH] user={} title='{}' body='{}'", userId, title, message);
    }
}
