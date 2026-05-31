package com.zync.authservice.grpc;

import com.zync.authservice.repository.AuthUserRepository;
import com.zync.common.security.JwtUtil;
import com.zync.common.tracing.grpc.TraceServerInterceptor;
import com.zync.proto.auth.AuthServiceGrpc;
import com.zync.proto.auth.GetUserRoleRequest;
import com.zync.proto.auth.TokenClaims;
import com.zync.proto.auth.UserRoleResponse;
import com.zync.proto.auth.ValidateTokenRequest;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * gRPC server for AuthService.
 * Exposes ValidateToken and GetUserRole RPCs for the API Gateway
 * and other internal services.
 *
 * Uses generated stubs from zync-proto module.
 */
@Component
@RequiredArgsConstructor
public class AuthGrpcServer {

    private static final Logger log = LoggerFactory.getLogger(AuthGrpcServer.class);

    private final JwtUtil jwtUtil;
    private final AuthUserRepository userRepository;
    private final TraceServerInterceptor traceInterceptor;

    @Value("${grpc.server.port:9081}")
    private int port;

    private Server server;

    @PostConstruct
    public void start() throws IOException {
        server = ServerBuilder.forPort(port)
                .intercept(traceInterceptor)
                .addService(new AuthServiceImpl())
                .build()
                .start();
        log.info("AuthService gRPC server started on port {}", port);
    }

    @PreDestroy
    public void stop() {
        if (server != null) {
            server.shutdown();
            log.info("AuthService gRPC server stopped");
        }
    }

    /**
     * Real implementation of AuthService gRPC contract.
     * Extends the generated base class from auth.proto.
     */
    private class AuthServiceImpl extends AuthServiceGrpc.AuthServiceImplBase {

        /**
         * Validate a JWT access token and return decoded claims.
         * Called by the API Gateway on every protected request.
         */
        @Override
        public void validateToken(ValidateTokenRequest request,
                                  StreamObserver<TokenClaims> responseObserver) {
            String token = request.getToken();
            if (token == null || token.isBlank()) {
                responseObserver.onNext(TokenClaims.newBuilder().setValid(false).build());
                responseObserver.onCompleted();
                return;
            }

            try {
                Claims claims = jwtUtil.parseToken(token);

                TokenClaims response = TokenClaims.newBuilder()
                        .setValid(true)
                        .setUserId(claims.getSubject())
                        .setEmail(claims.get("email", String.class) != null
                                ? claims.get("email", String.class) : "")
                        .setRole(claims.get("role", String.class) != null
                                ? claims.get("role", String.class) : "USER")
                        .setDeviceId(claims.get("did", String.class) != null
                                ? claims.get("did", String.class) : "")
                        .setTier(claims.get("tier", String.class) != null
                                ? claims.get("tier", String.class) : "FREE")
                        .setExpiresAt(claims.getExpiration() != null
                                ? claims.getExpiration().getTime() / 1000 : 0)
                        .setJti(claims.getId() != null ? claims.getId() : "")
                        .build();

                responseObserver.onNext(response);
                responseObserver.onCompleted();

            } catch (JwtException e) {
                log.debug("Token validation failed: {}", e.getMessage());
                responseObserver.onNext(TokenClaims.newBuilder().setValid(false).build());
                responseObserver.onCompleted();
            }
        }

        /**
         * Lightweight role lookup by user ID.
         * Used by the API Gateway for route-level RBAC.
         */
        @Override
        public void getUserRole(GetUserRoleRequest request,
                                StreamObserver<UserRoleResponse> responseObserver) {
            String userId = request.getUserId();
            if (userId == null || userId.isBlank()) {
                responseObserver.onError(
                        Status.INVALID_ARGUMENT
                                .withDescription("user_id is required")
                                .asRuntimeException());
                return;
            }

            userRepository.findById(userId).ifPresentOrElse(
                    user -> {
                        UserRoleResponse response = UserRoleResponse.newBuilder()
                                .setUserId(user.getId())
                                .setRole(user.getTier().name())
                                .build();
                        responseObserver.onNext(response);
                        responseObserver.onCompleted();
                    },
                    () -> responseObserver.onError(
                            Status.NOT_FOUND
                                    .withDescription("User not found: " + userId)
                                    .asRuntimeException())
            );
        }
    }
}
