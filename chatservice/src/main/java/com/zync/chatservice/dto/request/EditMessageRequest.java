package com.zync.chatservice.dto.request;

import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EditMessageRequest {
    private String content;
    private List<String> mentions;
}

