package com.zync.watchpartyservice.model.entity;

import com.zync.watchpartyservice.model.enums.PartyStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "watch_parties")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchParty {

    @Id
    @Column(name = "party_id", length = 36, nullable = false)
    private String partyId;

    @Column(name = "movie_id", length = 36, nullable = false)
    private String movieId;

    @Column(name = "host_user_id", length = 36, nullable = false)
    private String hostUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private PartyStatus status;

    @Column(name = "max_members", nullable = false)
    private int maxMembers;

    @Column(name = "current_position_secs", nullable = false)
    private long currentPositionSecs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "ended_at")
    private Instant endedAt;
}
