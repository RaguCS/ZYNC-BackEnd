package com.zync.userservice.dto.request;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ContactRequest { @NotBlank private String contactId; private String nickname; }
