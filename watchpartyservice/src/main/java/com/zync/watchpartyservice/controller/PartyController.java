package com.zync.watchpartyservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.watchpartyservice.dto.request.CreatePartyRequest;
import com.zync.watchpartyservice.dto.response.PartyResponse;
import com.zync.watchpartyservice.dto.response.PartyStreamTokenResponse;
import com.zync.watchpartyservice.service.PartyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/party")
@RequiredArgsConstructor
public class PartyController {

    private final PartyService partyService;

    /** Create a new watch party room. Caller becomes the host. */
    @PostMapping
    public ResponseEntity<ApiResponse<PartyResponse>> createParty(
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId,
            @Valid @RequestBody CreatePartyRequest request) {

        PartyResponse response = partyService.createParty(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok(response, requestId));
    }

    /** Get party details including live member list. */
    @GetMapping("/{partyId}")
    public ResponseEntity<ApiResponse<PartyResponse>> getParty(
            @PathVariable String partyId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        return ResponseEntity.ok(ApiResponse.ok(partyService.getParty(partyId), requestId));
    }

    /** Join an existing party room. */
    @PostMapping("/{partyId}/join")
    public ResponseEntity<ApiResponse<PartyResponse>> joinParty(
            @PathVariable String partyId,
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        return ResponseEntity.ok(ApiResponse.ok(partyService.joinParty(partyId, userId), requestId));
    }

    /** Leave a party room. Host auto-reassigned if others remain; party ends if last member. */
    @PostMapping("/{partyId}/leave")
    public ResponseEntity<Void> leaveParty(
            @PathVariable String partyId,
            @RequestHeader("X-User-ID") String userId) {

        partyService.leaveParty(partyId, userId);
        return ResponseEntity.noContent().build();
    }

    /** Transfer host role to another active member. Host-only. */
    @PatchMapping("/{partyId}/host/{newHostUserId}")
    public ResponseEntity<ApiResponse<PartyResponse>> transferHost(
            @PathVariable String partyId,
            @PathVariable String newHostUserId,
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        PartyResponse response = partyService.transferHost(partyId, userId, newHostUserId);
        return ResponseEntity.ok(ApiResponse.ok(response, requestId));
    }

    /** Kick a member from the party. Host-only. */
    @DeleteMapping("/{partyId}/members/{targetUserId}")
    public ResponseEntity<Void> kickMember(
            @PathVariable String partyId,
            @PathVariable String targetUserId,
            @RequestHeader("X-User-ID") String userId) {

        partyService.kickMember(partyId, userId, targetUserId);
        return ResponseEntity.noContent().build();
    }

    /** End the party room. Host-only. All members are removed and state is cleaned up. */
    @DeleteMapping("/{partyId}")
    public ResponseEntity<Void> endParty(
            @PathVariable String partyId,
            @RequestHeader("X-User-ID") String userId) {

        partyService.endParty(partyId, userId);
        return ResponseEntity.noContent().build();
    }

    /** Get a stream token for the party's movie. Requires active membership. */
    @GetMapping("/{partyId}/stream-token")
    public ResponseEntity<ApiResponse<PartyStreamTokenResponse>> getStreamToken(
            @PathVariable String partyId,
            @RequestHeader("X-User-ID") String userId,
            @RequestHeader(value = "X-User-Tier", defaultValue = "FREE") String tier,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        PartyStreamTokenResponse token = partyService.getStreamToken(partyId, userId, tier);
        return ResponseEntity.ok(ApiResponse.ok(token, requestId));
    }
}
