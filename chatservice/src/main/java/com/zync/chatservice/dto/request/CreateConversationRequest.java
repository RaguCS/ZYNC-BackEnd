package com.zync.chatservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CreateConversationRequest {
    @NotBlank
    private String type; // ONE_TO_ONE | GROUP | CHANNEL | STREAM

    private String title;

    private String description;

    @NotEmpty
    private List<String> memberIds;

    private Integer disappearingAfter;

    private Boolean isPublic;
}

