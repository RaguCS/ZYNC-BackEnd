package com.zync.movieservice.dto.response;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AdminUserSummary {

    private String userId;
    private long ratingCount;
    private double averageRatingGiven;
}
