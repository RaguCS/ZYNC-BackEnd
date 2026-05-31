package com.zync.chatservice.controller;

import com.zync.chatservice.dto.request.MediaConfirmRequest;
import com.zync.chatservice.dto.request.MediaPresignRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.chatservice.dto.response.MediaConfirmResponse;
import com.zync.chatservice.dto.response.MediaPresignResponse;
import com.zync.chatservice.service.MediaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Media Controller — Endpoints #36, #37
 * Two-step upload: pre-signed URL + confirmation.
 */
@RestController
@RequestMapping("/media")
@RequiredArgsConstructor
public class MediaController {

    private final MediaService mediaService;

    /** #36 — POST /media/presign — Get upload URL */
    @PostMapping("/presign")
    public ResponseEntity<ApiResponse<MediaPresignResponse>> getPresignedUrl(
            HttpServletRequest request, @Valid @RequestBody MediaPresignRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        MediaPresignResponse data = mediaService.getPresignedUrl(userId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #37 — POST /media/confirm — Confirm upload and get CDN URL */
    @PostMapping("/confirm")
    public ResponseEntity<ApiResponse<MediaConfirmResponse>> confirmUpload(
            HttpServletRequest request, @Valid @RequestBody MediaConfirmRequest body,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        MediaConfirmResponse data = mediaService.confirmUpload(userId, body);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }
}
