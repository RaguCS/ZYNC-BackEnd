package com.zync.userservice.model.entity;

import com.zync.userservice.model.enums.ContactStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.Instant;

@Entity
@Table(
    name = "contacts",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "contact_id"}),
    indexes = @Index(name = "idx_contacts_user_status", columnList = "user_id, status")
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Contact {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "contact_id", nullable = false)
    private User contact;
    @Column(length = 50)
    private String nickname;
    @Enumerated(EnumType.STRING) @Column(nullable = false) @Builder.Default
    private ContactStatus status = ContactStatus.PENDING;
    @CreationTimestamp @Column(updatable = false)
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;
}
