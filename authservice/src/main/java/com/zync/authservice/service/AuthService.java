package com.zync.authservice.service;

import com.zync.authservice.dto.request.LoginRequest;
import com.zync.authservice.dto.request.RefreshTokenRequest;
import com.zync.authservice.dto.request.RegisterRequest;
import com.zync.authservice.dto.response.AuthResponse;
import com.zync.authservice.dto.response.TokenResponse;
import com.zync.authservice.dto.response.WsTicketResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.authservice.model.entity.AuthUser;
import com.zync.authservice.model.entity.Device;
import com.zync.authservice.model.entity.RefreshToken;
import com.zync.authservice.model.enums.AccountStatus;
import com.zync.authservice.model.enums.Platform;
import com.zync.authservice.model.enums.Tier;
import com.zync.authservice.repository.AuthUserRepository;
import com.zync.authservice.repository.DeviceRepository;
import com.zync.authservice.repository.RefreshTokenRepository;
import com.zync.common.security.JwtUtil;
import com.zync.authservice.grpc.UserServiceGrpcClient;
import com.zync.authservice.kafka.AuthEventPublisher;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthUserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtUtil jwtUtil;
    private final UserServiceGrpcClient userServiceGrpcClient;
    private final AuthEventPublisher authEventPublisher;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Value("${jwt.refresh-token-expiry:604800}")
    private long refreshTokenExpiry;

    /** #1 — POST /auth/register */
    @Transactional
    @Traced("register")
    public AuthResponse register(RegisterRequest request, String deviceId) {
        if (userRepository.existsByUsername(request.getUsername()))
            throw new ApiException(ErrorCode.USERNAME_TAKEN);
        if (userRepository.existsByEmail(request.getEmail()))
            throw new ApiException(ErrorCode.EMAIL_TAKEN);

        String userId = "usr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        AuthUser user = AuthUser.builder()
                .id(userId).username(request.getUsername()).email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .tier(Tier.FREE).lastActiveAt(Instant.now()).build();
        user = userRepository.saveAndFlush(user);

        Device device = Device.builder()
                .id(deviceId).user(user).deviceName(request.getDeviceName())
                .platform(parsePlatform(request.getPlatform()))
                .pushToken(request.getPushToken()).lastActiveAt(Instant.now()).build();
        deviceRepository.saveAndFlush(device);

        // Create user profile in UserService via gRPC (non-blocking on failure)
        userServiceGrpcClient.createUserProfile(
                userId, request.getEmail(), request.getUsername(), request.getDisplayName());

        String accessToken = jwtUtil.generateAccessToken(userId, user.getUsername(), user.getTier().name());
        String refreshToken = createRefreshToken(user, deviceId);

        // Publish USER_REGISTERED event to auth.events (async, fire-and-forget)
        authEventPublisher.publishUserRegistered(userId, user.getUsername(), deviceId, request.getPlatform());

        return AuthResponse.builder().accessToken(accessToken).refreshToken(refreshToken)
                .expiresIn(3600).user(AuthResponse.UserSummary.builder()
                        .id(userId).username(user.getUsername())
                        .displayName(request.getDisplayName())
                        .avatarUrl(null).tier(user.getTier().name()).build()).build();
    }

    /** #2 — POST /auth/login */
    @Transactional
    @Traced("login")
    public AuthResponse login(LoginRequest request, String deviceId) {
        AuthUser user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS));
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash()))
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        if (user.getAccountStatus() == AccountStatus.SUSPENDED)
            throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
        if (user.getAccountStatus() == AccountStatus.DEACTIVATED)
            throw new ApiException(ErrorCode.ACCOUNT_DEACTIVATED);

        user.setLastActiveAt(Instant.now());
        userRepository.save(user);

        Device device = deviceRepository.findById(deviceId).orElse(
                Device.builder().id(deviceId).user(user).deviceName(request.getDeviceName())
                        .platform(parsePlatform(request.getPlatform())).pushToken(request.getPushToken()).build());
        device.setLastActiveAt(Instant.now());
        deviceRepository.save(device);

        String accessToken = jwtUtil.generateAccessToken(user.getId(), user.getUsername(), user.getTier().name());
        String refreshToken = createRefreshToken(user, deviceId);

        // Publish NEW_DEVICE_LOGIN event to auth.events (async, fire-and-forget)
        authEventPublisher.publishNewDeviceLogin(
                user.getId(), user.getUsername(), deviceId,
                request.getDeviceName(), request.getPlatform());

        return AuthResponse.builder().accessToken(accessToken).refreshToken(refreshToken)
                .expiresIn(3600).user(AuthResponse.UserSummary.builder()
                        .id(user.getId()).username(user.getUsername())
                        .displayName(null).avatarUrl(null).tier(user.getTier().name()).build()).build();
    }

    /** #3 — POST /auth/refresh */
    @Transactional
    @Traced("refreshToken")
    public TokenResponse refresh(RefreshTokenRequest request) {
        RefreshToken existing = refreshTokenRepository.findByTokenAndRevokedFalse(request.getRefreshToken())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_REFRESH_TOKEN));
        if (existing.getExpiresAt().isBefore(Instant.now()))
            throw new ApiException(ErrorCode.EXPIRED_REFRESH_TOKEN);

        existing.setRevoked(true);
        refreshTokenRepository.save(existing);

        AuthUser user = existing.getUser();
        String newAccessToken = jwtUtil.generateAccessToken(user.getId(), user.getUsername(), user.getTier().name());
        String newRefreshToken = createRefreshToken(user, existing.getDeviceId());

        // Publish TOKEN_REFRESHED event to auth.events (async, fire-and-forget)
        authEventPublisher.publishTokenRefreshed(user.getId(), existing.getDeviceId());

        return TokenResponse.builder().accessToken(newAccessToken)
                .refreshToken(newRefreshToken).expiresIn(3600).build();
    }

    /** #4 — POST /auth/logout */
    @Transactional
    @Traced("logout")
    public void logout(String userId, String deviceId) {
        refreshTokenRepository.revokeByUserIdAndDeviceId(userId, deviceId);
        deviceRepository.findByIdAndUserId(deviceId, userId).ifPresent(device -> {
            device.setActive(false);
            deviceRepository.save(device);
        });

        // Publish LOGOUT event to auth.events (async, fire-and-forget)
        authEventPublisher.publishLogout(userId, deviceId);
    }

    /** #5 — POST /auth/ws-ticket */
    @Traced("issueWsTicket")
    public WsTicketResponse issueWsTicket(String userId) {
        String ticket = "wst_" + UUID.randomUUID().toString().replace("-", "");
        return WsTicketResponse.builder().ticket(ticket).expiresIn(30).build();
    }

    private Platform parsePlatform(String value) {
        try {
            return Platform.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "Invalid platform '" + value + "' — expected one of: IOS, ANDROID, WEB, DESKTOP");
        }
    }

    private String createRefreshToken(AuthUser user, String deviceId) {
        String token = "rt_" + UUID.randomUUID();
        RefreshToken rt = RefreshToken.builder()
                .user(user).token(token).deviceId(deviceId)
                .expiresAt(Instant.now().plusSeconds(refreshTokenExpiry)).build();
        refreshTokenRepository.save(rt);
        return token;
    }
}
