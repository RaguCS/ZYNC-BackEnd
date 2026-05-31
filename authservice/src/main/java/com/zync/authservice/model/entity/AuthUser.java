package com.zync.authservice.model.entity;

import com.zync.authservice.model.enums.AccountStatus;
import com.zync.authservice.model.enums.Tier;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.Instant;

@Entity
@Table(name = "auth_users")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AuthUser {
    @Id @Column(length = 36)
    private String id;
    @Column(unique = true, nullable = false, length = 30)
    private String username;
    @Column(unique = true, nullable = false)
    private String email;
    @Column(nullable = false)
    private String passwordHash;
    @Enumerated(EnumType.STRING) @Column(nullable = false) @Builder.Default
    private Tier tier = Tier.FREE;
    @Enumerated(EnumType.STRING) @Column(nullable = false) @Builder.Default
    private AccountStatus accountStatus = AccountStatus.ACTIVE;
    private Instant lastActiveAt;
    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;
}
