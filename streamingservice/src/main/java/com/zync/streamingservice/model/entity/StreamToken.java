package com.zync.streamingservice.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "stream_tokens")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StreamToken {

    @Id
    @Column(name = "token_id", length = 64)
    private String tokenId;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "movie_id", nullable = false, length = 64)
    private String movieId;

    @Column(name = "party_id", length = 64)
    private String partyId;

    @Column(name = "tier", nullable = false, length = 20)
    private String tier;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "is_revoked", nullable = false)
    @Builder.Default
    private boolean revoked = false;
}
