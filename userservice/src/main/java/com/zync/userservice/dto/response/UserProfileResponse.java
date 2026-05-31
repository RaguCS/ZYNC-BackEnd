package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UserProfileResponse {
    private String id;
    private String username;
    private String email;
    private String displayName;
    private String bio;
    private String avatarUrl;
    private java.util.Map<String, String> profileLinks;
    private String tier;
    private String accountStatus;
    private java.time.Instant lastActiveAt;
    private java.time.Instant createdAt;
}
