package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UserPublicResponse {
    private String id;
    private String username;
    private String displayName;
    private String avatarUrl;
    private String bio;
    private java.util.Map<String, String> profileLinks;
    private boolean isContact;
    private boolean isBlocked;
    private int mutualContacts;
}
