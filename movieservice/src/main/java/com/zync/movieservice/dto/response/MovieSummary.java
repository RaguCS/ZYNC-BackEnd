package com.zync.movieservice.dto.response;

import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.model.enums.MovieStatus;
import lombok.*;

import java.math.BigDecimal;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovieSummary {

    private String id;
    private String title;
    private Integer releaseYear;
    private Integer durationMins;
    private String contentRating;
    private String posterUrl;
    private String backdropUrl;
    private String language;
    private boolean premium;
    private MovieStatus status;
    private BigDecimal averageRating;
    private int totalRatings;
    private long viewCount;

    public static MovieSummary from(Movie m) {
        return MovieSummary.builder()
            .id(m.getId())
            .title(m.getTitle())
            .releaseYear(m.getReleaseYear())
            .durationMins(m.getDurationMins())
            .contentRating(m.getContentRating())
            .posterUrl(m.getPosterUrl())
            .backdropUrl(m.getBackdropUrl())
            .language(m.getLanguage())
            .premium(m.isPremium())
            .status(m.getStatus())
            .averageRating(m.getAverageRating())
            .totalRatings(m.getTotalRatings())
            .viewCount(m.getViewCount())
            .build();
    }
}
