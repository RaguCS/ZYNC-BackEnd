package com.zync.chatservice.dto.request;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BanMemberRequest {
    private String reason;
    private Integer durationHours; // null = permanent
}

