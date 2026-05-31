package com.zync.chatservice.controller;

import com.zync.chatservice.dto.request.ReactionRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.chatservice.dto.response.ReactionListResponse;
import com.zync.chatservice.service.ReactionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Reaction Controller — Endpoints #24, #25, #26
 * Emoji reactions on messages.
 */
@RestController
@RequestMapping("/conversations/{convId}/messages/{messageId}/reactions")
@RequiredArgsConstructor
public class ReactionController {

    private final ReactionService reactionService;

    /** #24 — POST /conversations/:convId/messages/:messageId/reactions — Add reaction */
    @PostMapping
    public ResponseEntity<ApiResponse<ReactionListResponse.ReactionCreated>> addReaction(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @Valid @RequestBody ReactionRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        ReactionListResponse.ReactionCreated data = reactionService.addReaction(userId, convId, messageId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(data, requestId));
    }

    /** #25 — GET /conversations/:convId/messages/:messageId/reactions — List reactions */
    @GetMapping
    public ResponseEntity<ApiResponse<ReactionListResponse>> getReactions(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        ReactionListResponse data = reactionService.getReactions(userId, messageId);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #26 — DELETE /conversations/:convId/messages/:messageId/reactions/:emoji — Remove reaction */
    @DeleteMapping("/{emoji}")
    public ResponseEntity<Void> removeReaction(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @PathVariable String emoji) {

        String userId = (String) request.getAttribute("userId");
        reactionService.removeReaction(userId, convId, messageId, emoji);
        return ResponseEntity.noContent().build();
    }
}
