package com.zync.watchpartyservice.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class CreatePartyRequest {

    @NotBlank(message = "movieId is required")
    private String movieId;

    @Min(value = 2, message = "Party must allow at least 2 members")
    @Max(value = 20, message = "Party cannot exceed 20 members")
    private Integer maxMembers;

    /** Optional list of user IDs to invite — triggers PARTY_INVITE_SENT events. */
    private List<String> invitedUserIds;
}
