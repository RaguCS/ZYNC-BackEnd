package com.zync.chatservice.model.entity;

import com.zync.chatservice.model.enums.MediaContext;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "media")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Media {

    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by", nullable = false)
    private User uploadedBy;

    @Column(nullable = false)
    private String fileName;

    @Column(nullable = false, length = 100)
    private String mimeType;

    private long size;

    private String uploadUrl;

    private String cdnUrl;

    private String storageKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MediaContext context;

    @Builder.Default
    private boolean confirmed = false;

    private Instant expiresAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;
}

