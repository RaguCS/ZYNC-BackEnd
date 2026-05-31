package com.zync.userservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.userservice.dto.response.BlockResponse;
import com.zync.userservice.service.BlockService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/users/me/blocks") @RequiredArgsConstructor
public class BlockController {
    private final BlockService blockService;

    /** #13 — POST /users/me/blocks/:userId */
    @PostMapping("/{userId}")
    public ResponseEntity<ApiResponse<BlockResponse>> blockUser(HttpServletRequest request,
            @PathVariable String userId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String currentUserId = (String) request.getAttribute("userId");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(blockService.blockUser(currentUserId, userId), requestId));
    }
}
