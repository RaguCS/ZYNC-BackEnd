package com.zync.movieservice.dto.response;

import com.zync.movieservice.model.entity.MovieCast;
import com.zync.movieservice.model.enums.RoleType;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovieCastResponse {

    private CastMemberResponse castMember;
    private String characterName;
    private RoleType roleType;
    private int castOrder;

    public static MovieCastResponse from(MovieCast mc) {
        return MovieCastResponse.builder()
            .castMember(CastMemberResponse.from(mc.getCastMember()))
            .characterName(mc.getCharacterName())
            .roleType(mc.getRoleType())
            .castOrder(mc.getCastOrder())
            .build();
    }
}
