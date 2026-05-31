package com.zync.authservice.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.Instant;

@Entity
@Table(name = "refresh_tokens", indexes = {
    @Index(name = "idx_refresh_token", columnList = "token", unique = true)
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RefreshToken {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false)
    private AuthUser user;
    @Column(nullable = false, unique = true)
    private String token;
    @Column(nullable = false, length = 64)
    private String deviceId;
    @Builder.Default
    private boolean revoked = false;
    @Column(nullable = false)
    private Instant expiresAt;
    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;
}
