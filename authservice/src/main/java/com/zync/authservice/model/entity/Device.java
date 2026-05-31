package com.zync.authservice.model.entity;

import com.zync.authservice.model.enums.Platform;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.Instant;

@Entity
@Table(name = "devices")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Device {
    @Id @Column(length = 64)
    private String id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false)
    private AuthUser user;
    @Column(nullable = false, length = 100)
    private String deviceName;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Platform platform;
    private String pushToken;
    @Builder.Default
    private boolean isActive = true;
    private Instant lastActiveAt;
    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;
}
