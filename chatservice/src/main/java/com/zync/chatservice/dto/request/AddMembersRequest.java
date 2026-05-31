package com.zync.chatservice.dto.request;

import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AddMembersRequest {
    @NotEmpty
    private List<String> memberIds;
}

