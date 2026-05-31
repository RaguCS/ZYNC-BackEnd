package com.zync.chatservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MediaPresignRequest {
    @NotBlank
    private String fileName;

    @NotBlank
    private String mimeType;

    @Positive
    private long size;

    @NotBlank
    private String context; // MESSAGE | AVATAR | CHANNEL_AVATAR
}

