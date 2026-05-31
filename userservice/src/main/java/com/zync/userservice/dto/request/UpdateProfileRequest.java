package com.zync.userservice.dto.request;
import lombok.*;
import java.util.Map;
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UpdateProfileRequest { private String displayName; private String bio; private Map<String, String> profileLinks; }
