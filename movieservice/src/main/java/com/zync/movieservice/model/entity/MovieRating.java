package com.zync.movieservice.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
    name = "movie_ratings",
    uniqueConstraints = @UniqueConstraint(columnNames = {"movie_id", "user_id"}),
    indexes = @Index(name = "idx_movie_ratings_user_id", columnList = "user_id")
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovieRating {

    @Id @Column(length = 36)
    private String id;

    @Column(name = "movie_id", nullable = false, length = 36)
    private String movieId;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    @Column(nullable = false, precision = 3, scale = 1)
    private BigDecimal rating;

    @Column(columnDefinition = "TEXT")
    private String review;

    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;
}
