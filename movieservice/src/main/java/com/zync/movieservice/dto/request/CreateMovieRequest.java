package com.zync.movieservice.dto.request;

import com.zync.movieservice.model.enums.MovieStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CreateMovieRequest {

    @NotBlank(message = "Title is required")
    private String title;

    private String description;

    @Positive
    private Integer releaseYear;

    @Positive
    private Integer durationMins;

    private String contentRating;
    private String posterUrl;
    private String backdropUrl;
    private String trailerUrl;
    private String dashManifest;
    private String director;
    private String language;
    private Boolean premium;

    @Builder.Default
    private MovieStatus status = MovieStatus.INACTIVE;

    private List<String> categoryIds;
}
