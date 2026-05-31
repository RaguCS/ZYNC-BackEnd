package com.zync.chatservice.dto.response;

import lombok.*;

import java.util.Map;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MediaPresignResponse {
    private String mediaId;
    private String uploadUrl;
    private int expiresIn;
    private Map<String, String> fields;
}

