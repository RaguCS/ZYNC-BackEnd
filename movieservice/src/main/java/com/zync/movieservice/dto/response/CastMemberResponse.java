package com.zync.movieservice.dto.response;

import com.zync.movieservice.model.entity.CastMember;
import lombok.*;

import java.time.LocalDate;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CastMemberResponse {

    private String id;
    private String name;
    private String photoUrl;
    private String bio;
    private LocalDate birthDate;
    private String nationality;

    public static CastMemberResponse from(CastMember cm) {
        return CastMemberResponse.builder()
            .id(cm.getId())
            .name(cm.getName())
            .photoUrl(cm.getPhotoUrl())
            .bio(cm.getBio())
            .birthDate(cm.getBirthDate())
            .nationality(cm.getNationality())
            .build();
    }
}
