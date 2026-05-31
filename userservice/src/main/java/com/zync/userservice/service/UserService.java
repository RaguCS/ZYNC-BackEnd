package com.zync.userservice.service;

import com.zync.userservice.dto.request.UpdateProfileRequest;
import com.zync.userservice.dto.response.DeviceResponse;
import com.zync.userservice.dto.response.UserProfileResponse;
import com.zync.userservice.dto.response.UserPublicResponse;
import com.zync.userservice.dto.response.UserSearchResult;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.userservice.model.entity.User;
import com.zync.userservice.repository.BlockRepository;
import com.zync.userservice.repository.ContactRepository;
import com.zync.userservice.repository.UserRepository;
import com.zync.userservice.kafka.UserEventPublisher;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service @RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final ContactRepository contactRepository;
    private final BlockRepository blockRepository;
    private final UserEventPublisher userEventPublisher;

    /** #6 — GET /users/me */
    @Traced("getMyProfile")
    public UserProfileResponse getMyProfile(String userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        return UserProfileResponse.builder().id(user.getId()).username(user.getUsername()).email(user.getEmail())
                .displayName(user.getDisplayName()).bio(user.getBio()).avatarUrl(user.getAvatarUrl())
                .profileLinks(user.getProfileLinks()).tier(user.getTier().name()).accountStatus(user.getAccountStatus().name())
                .lastActiveAt(user.getLastActiveAt()).createdAt(user.getCreatedAt()).build();
    }

    /** #7 — PATCH /users/me */
    @Transactional @Traced("updateMyProfile")
    public UserProfileResponse updateMyProfile(String userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (request.getDisplayName() != null) user.setDisplayName(request.getDisplayName());
        if (request.getBio() != null) user.setBio(request.getBio());
        if (request.getProfileLinks() != null) user.setProfileLinks(request.getProfileLinks());
        userRepository.save(user);

        // Publish PROFILE_UPDATED event to user.events (async, fire-and-forget)
        userEventPublisher.publishProfileUpdated(userId, user.getUsername());

        return getMyProfile(userId);
    }

    /** #8 — GET /users/:userId */
    @Traced("getUserProfile")
    public UserPublicResponse getUserProfile(String currentUserId, String targetUserId) {
        User user = userRepository.findById(targetUserId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        boolean isContact = contactRepository.existsByUserIdAndContactId(currentUserId, targetUserId);
        boolean isBlocked = blockRepository.existsByBlockerIdAndBlockedId(currentUserId, targetUserId);
        return UserPublicResponse.builder().id(user.getId()).username(user.getUsername()).displayName(user.getDisplayName())
                .avatarUrl(user.getAvatarUrl()).bio(user.getBio()).profileLinks(user.getProfileLinks())
                .isContact(isContact).isBlocked(isBlocked).mutualContacts(0).build();
    }

    /** #9 — GET /users/search */
    @Traced("searchUsers")
    public List<UserSearchResult> searchUsers(String currentUserId, String query, int limit) {
        return userRepository.findByUsernameContainingIgnoreCaseOrDisplayNameContainingIgnoreCase(query, query).stream()
                .limit(limit).map(user -> UserSearchResult.builder().id(user.getId()).username(user.getUsername())
                        .displayName(user.getDisplayName()).avatarUrl(user.getAvatarUrl())
                        .isContact(contactRepository.existsByUserIdAndContactId(currentUserId, user.getId())).build()).toList();
    }

    /** #10 — GET /users/me/devices — List all sessions
     *  Note: Devices are owned by AuthService. This calls AuthService via gRPC.
     *  TODO: Implement gRPC client call to AuthService to fetch device list.
     */
    @Traced("getMyDevices")
    public List<DeviceResponse> getMyDevices(String userId, String currentDeviceId) {
        // TODO: Call AuthService via gRPC to get device list
        // For now return empty — devices are managed by AuthService
        return List.of();
    }
}
