package com.zync.userservice.grpc;

import com.zync.proto.user.*;
import com.zync.userservice.model.entity.User;
import com.zync.userservice.model.enums.AccountStatus;
import com.zync.userservice.repository.BlockRepository;
import com.zync.userservice.repository.ContactRepository;
import com.zync.userservice.repository.UserRepository;
import com.zync.common.tracing.grpc.TraceServerInterceptor;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * gRPC server for UserService.
 * Exposes user lookups, block checks, contact/friend checks,
 * and member validation for other internal services.
 *
 * Uses generated stubs from zync-proto module (user.proto).
 */
@Component
@RequiredArgsConstructor
public class UserGrpcServer {

    private static final Logger log = LoggerFactory.getLogger(UserGrpcServer.class);

    private final UserRepository userRepository;
    private final BlockRepository blockRepository;
    private final ContactRepository contactRepository;
    private final TraceServerInterceptor traceInterceptor;
    private final com.zync.userservice.kafka.UserEventPublisher userEventPublisher;

    @Value("${grpc.server.port:9082}")
    private int port;

    private Server server;

    @PostConstruct
    public void start() throws IOException {
        server = ServerBuilder.forPort(port)
                .intercept(traceInterceptor)
                .addService(new UserServiceImpl())
                .build()
                .start();
        log.info("UserService gRPC server started on port {}", port);
    }

    @PreDestroy
    public void stop() {
        if (server != null) {
            server.shutdown();
            log.info("UserService gRPC server stopped");
        }
    }

    // ───────────────────────────────────────────────────────────
    // Helper: convert JPA User entity → Protobuf UserProfile
    // ───────────────────────────────────────────────────────────
    private UserProfile toProto(User user) {
        UserProfile.Builder builder = UserProfile.newBuilder()
                .setId(user.getId())
                .setUsername(user.getUsername())
                .setDisplayName(user.getDisplayName() != null ? user.getDisplayName() : "")
                .setAvatarUrl(user.getAvatarUrl() != null ? user.getAvatarUrl() : "")
                .setBio(user.getBio() != null ? user.getBio() : "")
                .setEmail(user.getEmail())
                .setSubscription(user.getTier().name())
                .setStatus(user.getAccountStatus().name());
        if (user.getCreatedAt() != null) {
            builder.setCreatedAt(user.getCreatedAt().toEpochMilli());
        }
        return builder.build();
    }

    /**
     * Full implementation of UserService gRPC contract.
     */
    private class UserServiceImpl extends UserServiceGrpc.UserServiceImplBase {

        // ── GetUser ──────────────────────────────────────────
        @Override
        public void getUser(GetUserRequest request,
                            StreamObserver<UserProfile> responseObserver) {
            String userId = request.getUserId();
            if (userId == null || userId.isBlank()) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("user_id is required").asRuntimeException());
                return;
            }
            userRepository.findById(userId).ifPresentOrElse(
                    user -> {
                        responseObserver.onNext(toProto(user));
                        responseObserver.onCompleted();
                    },
                    () -> responseObserver.onError(Status.NOT_FOUND
                            .withDescription("User not found: " + userId).asRuntimeException())
            );
        }

        // ── GetUsersByIds ────────────────────────────────────
        @Override
        public void getUsersByIds(GetUsersByIdsRequest request,
                                  StreamObserver<GetUsersByIdsResponse> responseObserver) {
            List<String> ids = request.getUserIdsList();
            if (ids.isEmpty()) {
                responseObserver.onNext(GetUsersByIdsResponse.getDefaultInstance());
                responseObserver.onCompleted();
                return;
            }
            List<User> users = userRepository.findAllById(ids);
            GetUsersByIdsResponse.Builder resp = GetUsersByIdsResponse.newBuilder();
            for (User u : users) {
                resp.addUsers(toProto(u));
            }
            responseObserver.onNext(resp.build());
            responseObserver.onCompleted();
        }

        // ── CreateUser ───────────────────────────────────────
        @Override
        public void createUser(CreateUserRequest request,
                               StreamObserver<UserProfile> responseObserver) {
            if (request.getId().isBlank() || request.getEmail().isBlank()) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("id and email are required").asRuntimeException());
                return;
            }
            // Idempotency: if already exists by ID, return the existing profile
            var existingById = userRepository.findById(request.getId());
            if (existingById.isPresent()) {
                log.info("CreateUser idempotent hit (by ID): {}", request.getId());
                responseObserver.onNext(toProto(existingById.get()));
                responseObserver.onCompleted();
                return;
            }
            // Also check by username or email (stale data from previous test runs)
            String username = request.getUsername().isBlank()
                    ? request.getEmail().split("@")[0] : request.getUsername();
            var existingByUsername = userRepository.findByUsername(username);
            if (existingByUsername.isPresent()) {
                log.warn("CreateUser: username '{}' already taken by {}, updating ID to {}",
                        username, existingByUsername.get().getId(), request.getId());
                // Update existing record with the new auth user ID
                User existing = existingByUsername.get();
                existing.setId(request.getId());
                existing.setEmail(request.getEmail());
                if (!request.getDisplayName().isBlank()) {
                    existing.setDisplayName(request.getDisplayName());
                }
                userRepository.save(existing);
                responseObserver.onNext(toProto(existing));
                responseObserver.onCompleted();
                return;
            }
            try {
                User user = User.builder()
                        .id(request.getId())
                        .email(request.getEmail())
                        .username(username)
                        .displayName(request.getDisplayName().isBlank()
                                ? username : request.getDisplayName())
                        .build();
                userRepository.save(user);
                log.info("Created user profile via gRPC: {}", user.getId());

                // Publish USER_REGISTERED event to user.events (async, fire-and-forget)
                userEventPublisher.publishUserRegistered(user.getId(), user.getUsername());

                responseObserver.onNext(toProto(user));
                responseObserver.onCompleted();
            } catch (Exception e) {
                log.error("CreateUser failed for {}: {}", request.getId(), e.getMessage());
                responseObserver.onError(Status.ALREADY_EXISTS
                        .withDescription("User profile creation conflict: " + e.getMessage())
                        .asRuntimeException());
            }
        }

        // ── ValidateMembers ──────────────────────────────────
        @Override
        public void validateMembers(ValidateMembersRequest request,
                                    StreamObserver<ValidateMembersResponse> responseObserver) {
            List<String> requestedIds = request.getUserIdsList();
            List<User> found = userRepository.findAllById(requestedIds);
            List<String> foundActiveIds = found.stream()
                    .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE)
                    .map(User::getId)
                    .toList();
            List<String> invalidIds = new ArrayList<>(requestedIds);
            invalidIds.removeAll(foundActiveIds);

            responseObserver.onNext(ValidateMembersResponse.newBuilder()
                    .setAllValid(invalidIds.isEmpty())
                    .addAllInvalidIds(invalidIds)
                    .build());
            responseObserver.onCompleted();
        }

        // ── AreFriends ───────────────────────────────────────
        @Override
        public void areFriends(AreFriendsRequest request,
                               StreamObserver<AreFriendsResponse> responseObserver) {
            String a = request.getUserIdA();
            String b = request.getUserIdB();
            // Check both directions
            boolean friends = contactRepository.existsByUserIdAndContactId(a, b)
                    || contactRepository.existsByUserIdAndContactId(b, a);
            responseObserver.onNext(AreFriendsResponse.newBuilder()
                    .setFriends(friends).build());
            responseObserver.onCompleted();
        }

        // ── IsBlocked ────────────────────────────────────────
        @Override
        public void isBlocked(IsBlockedRequest request,
                              StreamObserver<IsBlockedResponse> responseObserver) {
            boolean blocked = blockRepository.existsByBlockerIdAndBlockedId(
                    request.getBlockerId(), request.getBlockedId());
            responseObserver.onNext(IsBlockedResponse.newBuilder()
                    .setBlocked(blocked).build());
            responseObserver.onCompleted();
        }

        // ── GetWatchHistory ──────────────────────────────────
        @Override
        public void getWatchHistory(GetWatchHistoryRequest request,
                                    StreamObserver<WatchHistoryResponse> responseObserver) {
            // TODO: Implement when WatchHistory entity/repo is added
            // For now, return empty result
            responseObserver.onNext(WatchHistoryResponse.newBuilder()
                    .setTotalCount(0).build());
            responseObserver.onCompleted();
        }

        // ── UpdateProgress ───────────────────────────────────
        @Override
        public void updateProgress(UpdateProgressRequest request,
                                   StreamObserver<Empty> responseObserver) {
            // TODO: Implement when WatchHistory entity/repo is added
            responseObserver.onNext(Empty.getDefaultInstance());
            responseObserver.onCompleted();
        }
    }
}
