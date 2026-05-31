package com.zync.movieservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.movieservice.dto.response.AdminAnalyticsResponse;
import com.zync.movieservice.service.AdminMovieService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// Guarded by AdminAuthInterceptor
@RestController
@RequestMapping("/admin/analytics")
@RequiredArgsConstructor
public class AdminAnalyticsController {

    private final AdminMovieService adminMovieService;

    @GetMapping
    public ResponseEntity<ApiResponse<AdminAnalyticsResponse>> getAnalytics(
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(adminMovieService.getAnalytics(), requestId));
    }
}
