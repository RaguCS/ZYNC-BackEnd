package com.zync.chatservice.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalTime;

@Entity
@Table(name = "notification_preferences")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class NotificationPreference {

    @Id
    @Column(length = 36)
    private String id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Builder.Default
    private boolean mentionsEnabled = true;

    @Builder.Default
    private boolean reactionsEnabled = true;

    @Builder.Default
    private boolean newMessageEnabled = true;

    @Builder.Default
    private boolean newContactEnabled = true;

    private LocalTime quietHoursStart;

    private LocalTime quietHoursEnd;

    @UpdateTimestamp
    private Instant updatedAt;
}

