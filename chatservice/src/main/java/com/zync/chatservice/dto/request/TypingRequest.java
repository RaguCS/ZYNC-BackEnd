package com.zync.chatservice.dto.request;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TypingRequest {
    private boolean typing;
}

