package com.zync.chatservice.dto.response;

import lombok.*;

import java.time.Instant;
import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PollResultResponse {
    private String id;
    private String question;
    private boolean isMultiple;
    private boolean isAnonymous;
    private Instant closesAt;
    private int totalVotes;
    private List<PollOptionResult> options;
    private Instant createdAt;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PollOptionResult {
        private String id;
        private String text;
        private int position;
        private int voteCount;
        private Double percentage;
        private Boolean votedByMe;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PollMessageResponse {
        private String id;
        private String type;
        private PollResultResponse poll;
        private Instant createdAt;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PollVoteResponse {
        private String pollId;
        private int totalVotes;
        private List<PollOptionResult> options;
    }
}

