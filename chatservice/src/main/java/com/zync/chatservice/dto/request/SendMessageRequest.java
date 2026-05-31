package com.zync.chatservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SendMessageRequest {
    @NotBlank
    private String type; // TEXT | IMAGE | VIDEO | AUDIO | FILE | POLL

    private String content;

    private String replyToMessageId;

    private List<String> mentions;

    @Builder.Default
    private boolean viewOnce = false;

    private Integer maxViews;

    private Instant disappearsAt;

    private Map<String, Object> metadata;
}

