package com.zync.movieservice.dto.response;

import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AdminAnalyticsResponse {

    private long totalMovies;
    private long activeMovies;
    private long inactiveMovies;
    private long processingMovies;
    private long premiumMovies;
    private long totalCategories;
    private long totalRatings;
    private double overallAverageRating;
    private List<MovieSummary> topViewedMovies;
    private List<MovieSummary> topRatedMovies;
}
