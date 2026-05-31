package com.zync.chatservice.controller;

import com.zync.chatservice.dto.request.EditMessageRequest;
import com.zync.chatservice.dto.request.ForwardMessageRequest;
import com.zync.chatservice.dto.request.ReadReceiptRequest;
import com.zync.chatservice.dto.request.SendMessageRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.chatservice.dto.response.MessageResponse;
import com.zync.common.dto.PaginatedResponse;
import com.zync.chatservice.service.MessageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Message Controller — Endpoints #18 to #23
 * Send, edit, delete, retrieve messages, read receipts, and forwarding.
 */
@RestController
@RequestMapping("/conversations/{convId}/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    /** #18 — POST /conversations/:convId/messages — Send message (also covers #27 type=POLL) */
    @PostMapping
    public ResponseEntity<ApiResponse<MessageResponse>> sendMessage(
            HttpServletRequest request, @PathVariable String convId,
            @Valid @RequestBody SendMessageRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        MessageResponse data = messageService.sendMessage(userId, convId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(data, requestId));
    }

    /** #19 — GET /conversations/:convId/messages — Message history */
    @GetMapping
    public ResponseEntity<PaginatedResponse<MessageResponse>> getMessages(
            HttpServletRequest request, @PathVariable String convId,
            @RequestParam(defaultValue = "30") int limit, @RequestParam(required = false) String cursor) {

        String userId = (String) request.getAttribute("userId");
        List<MessageResponse> data = messageService.getMessages(userId, convId, limit, cursor);
        return ResponseEntity.ok(PaginatedResponse.of(data, cursor, limit,
                data.size() >= limit, null, null));
    }

    /** #20 — PATCH /conversations/:convId/messages/:messageId — Edit message */
    @PatchMapping("/{messageId}")
    public ResponseEntity<ApiResponse<MessageResponse>> editMessage(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @RequestBody EditMessageRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        MessageResponse data = messageService.editMessage(userId, convId, messageId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #21 — DELETE /conversations/:convId/messages/:messageId?scope=EVERYONE — Delete message */
    @DeleteMapping("/{messageId}")
    public ResponseEntity<Void> deleteMessage(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @RequestParam(defaultValue = "ME") String scope) {

        String userId = (String) request.getAttribute("userId");
        messageService.deleteMessage(userId, convId, messageId, scope);
        return ResponseEntity.noContent().build();
    }

    /** #22 — POST /conversations/:convId/messages/:messageId/receipts — Mark as read */
    @PostMapping("/{messageId}/receipts")
    public ResponseEntity<Void> markAsRead(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @Valid @RequestBody ReadReceiptRequest body) {

        String userId = (String) request.getAttribute("userId");
        messageService.markAsRead(userId, convId, messageId, body);
        return ResponseEntity.noContent().build();
    }

    /** #23 — POST /conversations/:convId/messages/:messageId/forward — Forward message */
    @PostMapping("/{messageId}/forward")
    public ResponseEntity<ApiResponse<List<MessageResponse>>> forwardMessage(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @Valid @RequestBody ForwardMessageRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        List<MessageResponse> data = messageService.forwardMessage(userId, convId, messageId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }
}
