package com.zync.chatservice.model.entity;

import com.zync.chatservice.model.enums.ConversationType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(
    name = "conversations",
    indexes = {
        @Index(name = "idx_conversations_last_activity", columnList = "last_activity_at DESC"),
        @Index(name = "idx_conversations_public_type", columnList = "is_public, type")
    }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Conversation {

    @Id
    @Column(length = 36)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ConversationType type;

    @Column(length = 100)
    private String title;

    private String description;

    private String avatarUrl;

    @Builder.Default
    private boolean isPublic = false;

    private Integer disappearingAfter;

    @Builder.Default
    private int memberCount = 0;

    @Column(nullable = false, length = 36)
    private String createdBy;

    private Instant lastActivityAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;
}

