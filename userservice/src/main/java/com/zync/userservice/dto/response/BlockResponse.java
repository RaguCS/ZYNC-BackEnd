package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BlockResponse {
    private String blockerId;
    private String blockedId;
    private java.time.Instant createdAt;
}
