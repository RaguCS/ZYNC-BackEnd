package com.zync.userservice.model.entity;

import com.zync.userservice.model.enums.SubscriptionStatus;
import com.zync.userservice.model.enums.Tier;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.Instant;

@Entity
@Table(name = "subscriptions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Subscription {
    @Id @Column(length = 36)
    private String id;
    @OneToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;
    @Enumerated(EnumType.STRING) @Column(nullable = false) @Builder.Default
    private Tier tier = Tier.FREE;
    @Enumerated(EnumType.STRING) @Column(nullable = false) @Builder.Default
    private SubscriptionStatus status = SubscriptionStatus.ACTIVE;
    private Instant startedAt;
    private Instant expiresAt;
    private String paymentRef;
    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;
}
