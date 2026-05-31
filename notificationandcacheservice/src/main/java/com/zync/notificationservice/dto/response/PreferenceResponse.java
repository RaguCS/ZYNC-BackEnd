package com.zync.notificationservice.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PreferenceResponse {
    private boolean inAppEnabled;
    private boolean pushEnabled;
    private boolean emailEnabled;
    private String quietHoursStart;
    private String quietHoursEnd;
}
