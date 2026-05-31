package com.zync.chatservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.common.dto.PaginatedResponse;
import com.zync.chatservice.dto.request.AddMembersRequest;
import com.zync.chatservice.dto.request.ConversationSettingsRequest;
import com.zync.chatservice.dto.request.CreateConversationRequest;
import com.zync.chatservice.dto.response.*;
import com.zync.chatservice.service.ConversationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Conversation Controller — Endpoints #14 to #17
 * Inbox, group/channel creation, membership, and settings.
 */
@RestController
@RequestMapping("/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;

    /** #14 — POST /conversations — Create conversation */
    @PostMapping
    public ResponseEntity<ApiResponse<ConversationResponse>> createConversation(
            HttpServletRequest request,
            @Valid @RequestBody CreateConversationRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        ConversationResponse data = conversationService.createConversation(userId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(data, requestId));
    }

    /** #15 — GET /conversations — Inbox */
    @GetMapping
    public ResponseEntity<PaginatedResponse<ConversationInboxResponse>> getInbox(
            HttpServletRequest request,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "false") boolean archived) {

        String userId = (String) request.getAttribute("userId");
        List<ConversationInboxResponse> data = conversationService.getInbox(userId, limit, archived);
        return ResponseEntity.ok(PaginatedResponse.of(data, cursor, limit,
                data.size() >= limit, null, null));
    }

    /** #16 — PATCH /conversations/:convId/settings — Mute, notifications, disappearing */
    @PatchMapping("/{convId}/settings")
    public ResponseEntity<ApiResponse<ConversationResponse>> updateSettings(
            HttpServletRequest request,
            @PathVariable String convId,
            @RequestBody ConversationSettingsRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        ConversationResponse data = conversationService.updateSettings(userId, convId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #17 — POST /conversations/:convId/members — Add members */
    @PostMapping("/{convId}/members")
    public ResponseEntity<ApiResponse<ConversationResponse>> addMembers(
            HttpServletRequest request,
            @PathVariable String convId,
            @Valid @RequestBody AddMembersRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        ConversationResponse data = conversationService.addMembers(userId, convId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }
}
