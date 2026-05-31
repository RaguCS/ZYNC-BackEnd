package com.zync.notificationservice.dto.event;

import lombok.Data;

@Data
public class UpdatePreferenceRequest {
    private Boolean inAppEnabled;
    private Boolean pushEnabled;
    private Boolean emailEnabled;
    /** HH:MM format, e.g. "22:00". Null to clear. */
    private String quietHoursStart;
    private String quietHoursEnd;
}
