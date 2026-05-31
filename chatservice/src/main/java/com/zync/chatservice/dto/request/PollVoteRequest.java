package com.zync.chatservice.dto.request;

import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PollVoteRequest {
    @NotEmpty
    private List<String> optionIds;
}

