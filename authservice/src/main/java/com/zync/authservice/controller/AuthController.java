package com.zync.authservice.controller;

import com.zync.authservice.dto.request.LoginRequest;
import com.zync.authservice.dto.request.RefreshTokenRequest;
import com.zync.authservice.dto.request.RegisterRequest;
import com.zync.common.dto.ApiResponse;
import com.zync.authservice.dto.response.AuthResponse;
import com.zync.authservice.dto.response.TokenResponse;
import com.zync.authservice.dto.response.WsTicketResponse;
import com.zync.authservice.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /** #1 — POST /auth/register */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request,
            @RequestHeader("X-Device-ID") String deviceId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        AuthResponse data = authService.register(request, deviceId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(data, requestId));
    }

    /** #2 — POST /auth/login */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            @RequestHeader("X-Device-ID") String deviceId,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        AuthResponse data = authService.login(request, deviceId);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #3 — POST /auth/refresh */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(
            @Valid @RequestBody RefreshTokenRequest request,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        TokenResponse data = authService.refresh(request);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    /** #4 — POST /auth/logout */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request,
            @RequestHeader("X-Device-ID") String deviceId) {
        String userId = (String) request.getAttribute("userId");
        authService.logout(userId, deviceId);
        return ResponseEntity.noContent().build();
    }

    /** #5 — POST /auth/ws-ticket */
    @PostMapping("/ws-ticket")
    public ResponseEntity<ApiResponse<WsTicketResponse>> issueWsTicket(
            HttpServletRequest request,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        String userId = (String) request.getAttribute("userId");
        WsTicketResponse data = authService.issueWsTicket(userId);
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }
}
