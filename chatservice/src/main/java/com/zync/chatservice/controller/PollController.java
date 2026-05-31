package com.zync.chatservice.controller;

import com.zync.chatservice.dto.request.PollVoteRequest;
import com.zync.chatservice.dto.request.SendMessageRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.chatservice.dto.response.PollResultResponse;
import com.zync.chatservice.service.PollService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Poll Controller — Endpoints #27, #28
 * Poll creation (as message type=POLL) and voting.
 */
@RestController
@RequestMapping("/conversations/{convId}")
@RequiredArgsConstructor
public class PollController {

    private final PollService pollService;

    /** #27 — POST /conversations/:convId/polls — Create poll message (type=POLL) */
    @PostMapping("/polls")
    public ResponseEntity<ApiResponse<PollResultResponse.PollMessageResponse>> createPollMessage(
            HttpServletRequest request, @PathVariable String convId,
            @Valid @RequestBody SendMessageRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        PollResultResponse.PollMessageResponse data = pollService.createPollMessage(userId, convId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(data, requestId));
    }

    /** #28 — POST /conversations/:convId/messages/:messageId/poll/vote — Cast vote */
    @PostMapping("/messages/{messageId}/poll/vote")
    public ResponseEntity<ApiResponse<PollResultResponse.PollVoteResponse>> castVote(
            HttpServletRequest request, @PathVariable String convId, @PathVariable String messageId,
            @Valid @RequestBody PollVoteRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {

        String userId = (String) request.getAttribute("userId");
        PollResultResponse.PollVoteResponse data = pollService.castVote(userId, convId, messageId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }
}
