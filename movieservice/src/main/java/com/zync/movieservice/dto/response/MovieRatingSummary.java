package com.zync.movieservice.dto.response;

import com.zync.movieservice.model.entity.MovieRating;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovieRatingSummary {

    private String id;
    private String userId;
    private BigDecimal rating;
    private String review;
    private Instant createdAt;

    public static MovieRatingSummary from(MovieRating r) {
        return MovieRatingSummary.builder()
            .id(r.getId())
            .userId(r.getUserId())
            .rating(r.getRating())
            .review(r.getReview())
            .createdAt(r.getCreatedAt())
            .build();
    }
}
