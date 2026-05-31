package com.zync.userservice.controller;

import com.zync.userservice.dto.request.ContactActionRequest;
import com.zync.userservice.dto.request.ContactRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.userservice.dto.response.ContactResponse;
import com.zync.userservice.service.ContactService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/users/me/contacts") @RequiredArgsConstructor
public class ContactController {
    private final ContactService contactService;

    /** #11 — POST /users/me/contacts */
    @PostMapping
    public ResponseEntity<ApiResponse<ContactResponse>> sendContactRequest(HttpServletRequest request,
            @Valid @RequestBody ContactRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(contactService.sendContactRequest(userId, body), requestId));
    }

    /** #12 — PATCH /users/me/contacts/:userId */
    @PatchMapping("/{userId}")
    public ResponseEntity<ApiResponse<ContactResponse>> updateContactStatus(HttpServletRequest request,
            @PathVariable String userId, @Valid @RequestBody ContactActionRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String currentUserId = (String) request.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.ok(contactService.updateContactStatus(currentUserId, userId, body), requestId));
    }
}
