package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UserSearchResult {
    private String id;
    private String username;
    private String displayName;
    private String avatarUrl;
    private boolean isContact;
}
