package com.zync.userservice.dto.response;
import lombok.*;
import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SubscriptionResponse {
    private String tier; private String status; private Instant startedAt; private Instant expiresAt; private String paymentRef; private Limits limits;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Limits { private int messagesPerMin; private String searchScope; private String maxFileSize; private int refreshTokenDays; }
}
