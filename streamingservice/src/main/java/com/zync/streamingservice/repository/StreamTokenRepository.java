package com.zync.streamingservice.repository;

import com.zync.streamingservice.model.entity.StreamToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

public interface StreamTokenRepository extends JpaRepository<StreamToken, String> {

    Optional<StreamToken> findByTokenIdAndRevokedFalse(String tokenId);

    @Modifying
    @Query("UPDATE StreamToken t SET t.revoked = true WHERE t.tokenId = :tokenId")
    int revokeToken(String tokenId);

    @Modifying
    @Query("DELETE FROM StreamToken t WHERE t.expiresAt < :cutoff")
    int deleteExpiredTokens(Instant cutoff);
}
