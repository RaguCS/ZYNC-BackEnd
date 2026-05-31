package com.zync.watchpartyservice.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(
    name = "party_members",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_party_member",
        columnNames = {"party_id", "user_id"}
    )
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PartyMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "party_id", length = 36, nullable = false)
    private String partyId;

    @Column(name = "user_id", length = 36, nullable = false)
    private String userId;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    @Column(name = "is_active", nullable = false)
    private boolean active;
}
