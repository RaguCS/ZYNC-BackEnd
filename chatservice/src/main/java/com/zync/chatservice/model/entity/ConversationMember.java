package com.zync.chatservice.model.entity;

import com.zync.chatservice.model.enums.MemberRole;
import com.zync.chatservice.model.enums.NotificationLevel;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(
    name = "conversation_members",
    uniqueConstraints = @UniqueConstraint(columnNames = {"conversation_id", "user_id"}),
    indexes = @Index(name = "idx_conv_members_user_archived", columnList = "user_id, archived")
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ConversationMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private MemberRole role = MemberRole.MEMBER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private NotificationLevel notifications = NotificationLevel.ALL;

    private Instant mutedUntil;

    @Column(length = 36)
    private String lastReadMessageId;

    @Builder.Default
    private int unreadCount = 0;

    @Builder.Default
    private boolean archived = false;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant joinedAt;
}

