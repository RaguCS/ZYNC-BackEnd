package com.zync.movieservice.model.entity;

import com.zync.movieservice.model.enums.RoleType;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
    name = "movie_cast",
    uniqueConstraints = @UniqueConstraint(columnNames = {"movie_id", "cast_member_id"})
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovieCast {

    @Id @Column(length = 36)
    private String id;

    @Column(name = "movie_id", insertable = false, updatable = false)
    private String movieId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "movie_id", nullable = false)
    private Movie movie;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cast_member_id", nullable = false)
    private CastMember castMember;

    @Column(length = 255)
    private String characterName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20) @Builder.Default
    private RoleType roleType = RoleType.SUPPORTING;

    @Column(nullable = false) @Builder.Default
    private int castOrder = 0;
}
