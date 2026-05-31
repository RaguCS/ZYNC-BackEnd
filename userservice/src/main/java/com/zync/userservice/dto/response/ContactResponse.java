package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ContactResponse {
    private String userId;
    private String contactId;
    private String nickname;
    private String status;
    private java.time.Instant createdAt;
}
