package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReactionListResponse {
    private int total;
    private Map<String, Integer> summary;
    private List<ReactionDetail> details;
    private List<String> myReactions;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class ReactionDetail {
        private String emoji;
        private int count;
        private List<Reactor> reactors;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Reactor {
        private String id;
        private String displayName;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class ReactionCreated {
        private String messageId;
        private String userId;
        private String emoji;
        private Instant createdAt;
    }
}

