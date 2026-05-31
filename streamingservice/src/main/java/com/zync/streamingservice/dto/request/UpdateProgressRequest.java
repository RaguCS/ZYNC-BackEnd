package com.zync.streamingservice.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class UpdateProgressRequest {

    @NotNull
    @Min(0)
    private Integer progressSecs;

    @Min(0)
    private Integer durationSecs;
}
