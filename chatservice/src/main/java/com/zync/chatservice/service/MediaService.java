package com.zync.chatservice.service;

import com.zync.chatservice.dto.request.MediaConfirmRequest;
import com.zync.chatservice.dto.request.MediaPresignRequest;
import com.zync.chatservice.dto.response.MediaConfirmResponse;
import com.zync.chatservice.dto.response.MediaPresignResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.chatservice.model.entity.Media;
import com.zync.chatservice.model.entity.User;
import com.zync.chatservice.model.enums.MediaContext;
import com.zync.chatservice.repository.MediaRepository;
import com.zync.chatservice.repository.UserRepository;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MediaService {

    private final MediaRepository mediaRepository;
    private final UserRepository userRepository;
    private final UserResolver userResolver;

    /** Endpoint #36 — POST /media/presign */
    @Transactional
    @Traced("getPresignedUrl")
    public MediaPresignResponse getPresignedUrl(String userId, MediaPresignRequest request) {
        User user = userResolver.resolveUser(userId);

        String mediaId = "med_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String storageKey = "uploads/" + mediaId + getExtension(request.getFileName());

        Media media = Media.builder()
                .id(mediaId)
                .uploadedBy(user)
                .fileName(request.getFileName())
                .mimeType(request.getMimeType())
                .size(request.getSize())
                .context(MediaContext.valueOf(request.getContext()))
                .storageKey(storageKey)
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        mediaRepository.save(media);

        // TODO: Generate actual S3 pre-signed URL
        String uploadUrl = "https://zync-uploads.s3.amazonaws.com/" + storageKey;

        return MediaPresignResponse.builder()
                .mediaId(mediaId)
                .uploadUrl(uploadUrl)
                .expiresIn(300)
                .fields(Map.of(
                        "Content-Type", request.getMimeType(),
                        "key", storageKey,
                        "x-amz-acl", "private"
                ))
                .build();
    }

    /** Endpoint #37 — POST /media/confirm */
    @Transactional
    @Traced("confirmUpload")
    public MediaConfirmResponse confirmUpload(String userId, MediaConfirmRequest request) {
        Media media = mediaRepository.findByIdAndUploadedById(request.getMediaId(), userId)
                .orElseThrow(() -> new ApiException(ErrorCode.MEDIA_NOT_FOUND));

        // TODO: Verify file actually exists in S3
        String cdnUrl = "https://cdn.zync.io/" + media.getStorageKey();
        media.setCdnUrl(cdnUrl);
        media.setConfirmed(true);
        mediaRepository.save(media);

        return MediaConfirmResponse.builder()
                .mediaId(media.getId())
                .cdnUrl(cdnUrl)
                .mimeType(media.getMimeType())
                .size(media.getSize())
                .build();
    }

    private String getExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot) : "";
    }
}
