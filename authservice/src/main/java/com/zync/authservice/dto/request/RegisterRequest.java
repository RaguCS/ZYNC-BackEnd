package com.zync.authservice.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RegisterRequest {
    @NotBlank @Size(min = 3, max = 30) private String username;
    @NotBlank @Email private String email;
    @NotBlank @Size(min = 8, max = 128) private String password;
    @Size(max = 50) private String displayName;
    @NotBlank private String deviceName;
    @NotBlank private String platform;
    private String pushToken;
}
