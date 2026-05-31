package com.zync.movieservice.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "cast_members")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CastMember {

    @Id @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(length = 2048)
    private String photoUrl;

    @Column(columnDefinition = "TEXT")
    private String bio;

    private LocalDate birthDate;

    @Column(length = 100)
    private String nationality;

    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;
}
