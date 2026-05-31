package com.zync.streamingservice.dto.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class StreamTokenResponse {
    private String streamToken;
    private String manifestUrl;
    private int expiresIn;
    private String userId;
    private String movieId;
    private String tier;
}
