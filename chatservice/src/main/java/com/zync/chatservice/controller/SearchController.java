package com.zync.chatservice.controller;

import com.zync.common.dto.PaginatedResponse;
import com.zync.chatservice.dto.response.SearchConversationResult;
import com.zync.chatservice.dto.response.SearchMessageResult;
import com.zync.chatservice.service.SearchService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Search Controller — Endpoints #32, #33
 * Full-text search across messages and conversations.
 */
@RestController
@RequestMapping("/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;

    /** #32 — GET /search/messages — Search messages */
    @GetMapping("/messages")
    public ResponseEntity<PaginatedResponse<SearchMessageResult>> searchMessages(
            HttpServletRequest request, @RequestParam String q,
            @RequestParam(required = false) String convId,
            @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {

        String userId = (String) request.getAttribute("userId");
        List<SearchMessageResult> data = searchService.searchMessages(userId, q, convId, limit);
        return ResponseEntity.ok(PaginatedResponse.of(data, cursor, limit,
                data.size() >= limit, null, null));
    }

    /** #33 — GET /search/conversations — Search conversations */
    @GetMapping("/conversations")
    public ResponseEntity<PaginatedResponse<SearchConversationResult>> searchConversations(
            HttpServletRequest request, @RequestParam String q,
            @RequestParam(defaultValue = "10") int limit, @RequestParam(required = false) String cursor) {

        String userId = (String) request.getAttribute("userId");
        List<SearchConversationResult> data = searchService.searchConversations(userId, q, limit);
        return ResponseEntity.ok(PaginatedResponse.of(data, cursor, limit,
                data.size() >= limit, null, null));
    }
}
