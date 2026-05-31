package com.zync.userservice.service;

import com.zync.userservice.dto.response.BlockResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.userservice.model.entity.Block;
import com.zync.userservice.model.entity.User;
import com.zync.userservice.repository.BlockRepository;
import com.zync.userservice.repository.UserRepository;
import com.zync.userservice.kafka.UserEventPublisher;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class BlockService {
    private final BlockRepository blockRepository;
    private final UserRepository userRepository;
    private final UserEventPublisher userEventPublisher;

    /** #13 — POST /users/me/blocks/:userId */
    @Transactional @Traced("blockUser")
    public BlockResponse blockUser(String blockerId, String blockedId) {
        if (blockRepository.existsByBlockerIdAndBlockedId(blockerId, blockedId))
            throw new ApiException(ErrorCode.ALREADY_BLOCKED);
        User blocker = userRepository.findById(blockerId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        User blocked = userRepository.findById(blockedId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        Block block = Block.builder().blocker(blocker).blocked(blocked).build();
        blockRepository.save(block);

        // Publish USER_BLOCKED event to user.events (async, fire-and-forget)
        userEventPublisher.publishUserBlocked(blockerId, blockedId);

        return BlockResponse.builder().blockerId(blockerId).blockedId(blockedId).createdAt(block.getCreatedAt()).build();
    }
}
