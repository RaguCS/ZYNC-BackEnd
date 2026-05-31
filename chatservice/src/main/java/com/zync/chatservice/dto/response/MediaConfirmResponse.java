package com.zync.chatservice.dto.response;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MediaConfirmResponse {
    private String mediaId;
    private String cdnUrl;
    private String mimeType;
    private long size;
}

