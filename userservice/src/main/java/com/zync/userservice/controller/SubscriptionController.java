package com.zync.userservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.userservice.dto.response.SubscriptionResponse;
import com.zync.userservice.dto.response.UpgradeResponse;
import com.zync.userservice.service.SubscriptionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/subscriptions") @RequiredArgsConstructor
public class SubscriptionController {
    private final SubscriptionService subscriptionService;

    /** #38 — GET /subscriptions/me */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<SubscriptionResponse>> getCurrentPlan(HttpServletRequest request,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.ok(subscriptionService.getCurrentPlan(userId), requestId));
    }

    /** #39 — POST /subscriptions/upgrade */
    @PostMapping("/upgrade")
    public ResponseEntity<ApiResponse<UpgradeResponse>> initiateUpgrade(HttpServletRequest request,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.ok(subscriptionService.initiateUpgrade(userId), requestId));
    }
}
