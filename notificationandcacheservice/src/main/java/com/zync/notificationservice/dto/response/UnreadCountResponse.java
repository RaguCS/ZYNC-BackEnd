package com.zync.notificationservice.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class UnreadCountResponse {
    private int unreadCount;
}
