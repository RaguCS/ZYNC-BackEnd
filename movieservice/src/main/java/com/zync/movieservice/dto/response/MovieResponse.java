package com.zync.movieservice.dto.response;

import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.model.enums.MovieStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovieResponse {

    private String id;
    private String title;
    private String description;
    private Integer releaseYear;
    private Integer durationMins;
    private String contentRating;
    private String posterUrl;
    private String backdropUrl;
    private String trailerUrl;
    private String dashManifest;
    private String director;
    private String language;
    private boolean premium;
    private MovieStatus status;
    private BigDecimal averageRating;
    private int totalRatings;
    private long viewCount;
    private List<CategoryResponse> categories;
    private List<MovieCastResponse> cast;
    private Instant createdAt;
    private Instant updatedAt;

    public static MovieResponse from(Movie m) {
        return MovieResponse.builder()
            .id(m.getId())
            .title(m.getTitle())
            .description(m.getDescription())
            .releaseYear(m.getReleaseYear())
            .durationMins(m.getDurationMins())
            .contentRating(m.getContentRating())
            .posterUrl(m.getPosterUrl())
            .backdropUrl(m.getBackdropUrl())
            .trailerUrl(m.getTrailerUrl())
            .dashManifest(m.getDashManifest())
            .director(m.getDirector())
            .language(m.getLanguage())
            .premium(m.isPremium())
            .status(m.getStatus())
            .averageRating(m.getAverageRating())
            .totalRatings(m.getTotalRatings())
            .viewCount(m.getViewCount())
            .categories(m.getCategories().stream().map(CategoryResponse::from).collect(Collectors.toList()))
            .cast(m.getCast().stream().map(MovieCastResponse::from).collect(Collectors.toList()))
            .createdAt(m.getCreatedAt())
            .updatedAt(m.getUpdatedAt())
            .build();
    }
}
