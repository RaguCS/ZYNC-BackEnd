package com.zync.chatservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReadReceiptRequest {
    @NotBlank
    private String status; // READ
}

