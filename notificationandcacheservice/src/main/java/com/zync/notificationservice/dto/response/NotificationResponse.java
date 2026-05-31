package com.zync.notificationservice.dto.response;

import com.zync.notificationservice.model.enums.NotificationType;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class NotificationResponse {
    private Long id;
    private NotificationType type;
    private String title;
    private String message;
    private String sourceUserId;
    private String referenceId;
    private boolean read;
    private Instant createdAt;
}
