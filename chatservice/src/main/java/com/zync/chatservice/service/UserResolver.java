package com.zync.chatservice.service;

import com.zync.chatservice.model.entity.User;
import com.zync.chatservice.model.enums.AccountStatus;
import com.zync.chatservice.model.enums.Tier;
import com.zync.chatservice.repository.UserRepository;
import com.zync.chatservice.grpc.UserServiceGrpcClient;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.proto.user.UserProfile;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Resolves User entities for Chat Service.
 *
 * Chat Service maintains a local users table (zync_chat.users) for FK relationships.
 * This resolver checks local DB first, then fetches from User Service via gRPC
 * and creates a local record ("lazy sync").
 *
 * This ensures Chat Service works even if the user was created after the last sync.
 */
@Service
@RequiredArgsConstructor
public class UserResolver {

    private static final Logger log = LoggerFactory.getLogger(UserResolver.class);

    private final UserRepository userRepository;
    private final UserServiceGrpcClient userServiceGrpcClient;

    /**
     * Find or fetch a user by ID. If not in local DB, fetch via gRPC and create locally.
     *
     * @throws ApiException with USER_NOT_FOUND if user doesn't exist anywhere
     */
    @Transactional
    public User resolveUser(String userId) {
        // 1. Check local DB first
        Optional<User> local = userRepository.findById(userId);
        if (local.isPresent()) {
            return local.get();
        }

        // 2. Fetch from User Service via gRPC
        log.info("User {} not in local chat DB — fetching via gRPC from User Service", userId);
        UserProfile profile = userServiceGrpcClient.getUser(userId);
        if (profile == null || profile.getId().isEmpty()) {
            throw new ApiException(ErrorCode.USER_NOT_FOUND);
        }

        // 3. Create local record for FK relationships
        User user = User.builder()
                .id(profile.getId())
                .username(profile.getUsername())
                .email(profile.getEmail())
                .displayName(profile.getDisplayName().isEmpty() ? profile.getUsername() : profile.getDisplayName())
                .password("gRPC_SYNCED_NO_PASSWORD")  // placeholder — Chat never authenticates
                .avatarUrl(profile.getAvatarUrl().isEmpty() ? null : profile.getAvatarUrl())
                .bio(profile.getBio().isEmpty() ? null : profile.getBio())
                .tier(parseTier(profile.getSubscription()))
                .accountStatus(parseStatus(profile.getStatus()))
                .build();

        user = userRepository.save(user);
        log.info("Synced user {} ({}) into chat local DB", user.getId(), user.getUsername());
        return user;
    }

    private Tier parseTier(String tier) {
        try { return Tier.valueOf(tier); } catch (Exception e) { return Tier.FREE; }
    }

    private AccountStatus parseStatus(String status) {
        try { return AccountStatus.valueOf(status); } catch (Exception e) { return AccountStatus.ACTIVE; }
    }
}

