package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DeviceResponse {
    private String id;
    private String deviceName;
    private String platform;
    private boolean isActive;
    private java.time.Instant lastActiveAt;
    private boolean isCurrent;
}
