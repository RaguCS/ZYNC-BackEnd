package com.zync.movieservice.dto.request;

import com.zync.movieservice.model.enums.MovieStatus;
import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UpdateMovieRequest {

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
    private Boolean premium;
    private MovieStatus status;
    private List<String> categoryIds;
}
