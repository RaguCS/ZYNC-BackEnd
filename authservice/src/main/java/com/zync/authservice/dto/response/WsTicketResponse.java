package com.zync.authservice.dto.response;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WsTicketResponse {
    private String ticket;
    private int expiresIn;
}
