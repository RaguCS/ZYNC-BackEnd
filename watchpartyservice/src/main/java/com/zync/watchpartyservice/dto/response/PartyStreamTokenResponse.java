package com.zync.watchpartyservice.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PartyStreamTokenResponse {
    private String streamToken;
    private String manifestUrl;
    private int expiresIn;
    private String partyId;
    private String movieId;
}
