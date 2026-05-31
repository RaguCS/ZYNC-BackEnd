package com.zync.chatservice.controller;

import com.zync.chatservice.dto.request.BanMemberRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.chatservice.dto.response.ChannelDiscoverResponse;
import com.zync.common.dto.PaginatedResponse;
import com.zync.chatservice.dto.response.StreamResponse;
import com.zync.chatservice.service.ChannelService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Channel Controller — Endpoints #29, #30, #31
 * Public broadcast channels and live stream management.
 */
@RestController
@RequestMapping("/channels")
@RequiredArgsConstructor
public class ChannelController {

    private final ChannelService channelService;

    /** #29 — GET /channels/discover — Browse public channels */
    @GetMapping("/discover")
    public ResponseEntity<PaginatedResponse<ChannelDiscoverResponse>> discoverChannels(
            HttpServletRequest request, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {

        String userId = (String) request.getAttribute("userId");
        List<ChannelDiscoverResponse> data = channelService.discoverChannels(userId, q, limit);
        return ResponseEntity.ok(PaginatedResponse.of(data, cursor, limit,
                data.size() >= limit, null, null));
    }

    /** #30 — POST /channels/:channelId/stream/start — Start live stream */
    @PostMapping("/{channelId}/stream/start")
    public ResponseEntity<ApiResponse<StreamResponse>> startStream(
            HttpServletRequest request, @PathVariable String channelId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        StreamResponse data = channelService.startStream(userId, channelId);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #31 — POST /channels/:channelId/ban/:userId — Ban member */
    @PostMapping("/{channelId}/ban/{targetUserId}")
    public ResponseEntity<Void> banMember(
            HttpServletRequest request, @PathVariable String channelId, @PathVariable String targetUserId,
            @RequestBody(required = false) BanMemberRequest body) {

        String actorUserId = (String) request.getAttribute("userId");
        channelService.banMember(actorUserId, channelId, targetUserId, body);
        return ResponseEntity.noContent().build();
    }
}
