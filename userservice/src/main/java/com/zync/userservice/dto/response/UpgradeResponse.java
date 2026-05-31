package com.zync.userservice.dto.response;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UpgradeResponse {
    private String paymentIntentId;
    private String clientSecret;
    private int amount;
    private String currency;
    private String redirectUrl;
}
