package com.zync.authservice.dto.response;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AuthResponse {
    private String accessToken;
    private String refreshToken;
    private int expiresIn;
    private UserSummary user;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class UserSummary {
        private String id; private String username; private String displayName; private String avatarUrl; private String tier;
    }
}
