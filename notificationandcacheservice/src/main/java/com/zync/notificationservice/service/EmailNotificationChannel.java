package com.zync.notificationservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Email notification channel — logs the dispatch.
 * Replace the body of send() with JavaMailSender/SendGrid calls when ready.
 */
@Slf4j
@Component
public class EmailNotificationChannel {

    @Value("${notification.email.enabled:false}")
    private boolean enabled;

    public void send(String userId, String title, String message) {
        if (!enabled) return;
        // TODO: replace with SMTP / SendGrid call
        log.info("[EMAIL] user={} subject='{}' body='{}'", userId, title, message);
    }
}
