package com.zync.movieservice.model.entity;

import com.zync.movieservice.model.enums.MovieStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "movies")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Movie {

    @Id @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 500)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    private Integer releaseYear;
    private Integer durationMins;

    @Column(length = 10)
    private String contentRating;

    @Column(length = 2048)
    private String posterUrl;

    @Column(length = 2048)
    private String backdropUrl;

    @Column(length = 2048)
    private String trailerUrl;

    @Column(length = 2048)
    private String dashManifest;

    @Column(length = 255)
    private String director;

    @Column(length = 50)
    private String language;

    @Column(name = "is_premium", nullable = false) @Builder.Default
    private boolean isPremium = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20) @Builder.Default
    private MovieStatus status = MovieStatus.INACTIVE;

    @Column(nullable = false, precision = 3, scale = 2) @Builder.Default
    private BigDecimal averageRating = BigDecimal.ZERO;

    @Column(nullable = false) @Builder.Default
    private int totalRatings = 0;

    @Column(nullable = false) @Builder.Default
    private long viewCount = 0L;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "movie_categories",
        joinColumns = @JoinColumn(name = "movie_id"),
        inverseJoinColumns = @JoinColumn(name = "category_id")
    )
    @Builder.Default
    private Set<Category> categories = new HashSet<>();

    @OneToMany(mappedBy = "movie", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("castOrder ASC")
    @Builder.Default
    private List<MovieCast> cast = new ArrayList<>();

    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;
}
