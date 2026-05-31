package com.zync.watchpartyservice.repository;

import com.zync.watchpartyservice.model.entity.WatchParty;
import com.zync.watchpartyservice.model.enums.PartyStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WatchPartyRepository extends JpaRepository<WatchParty, String> {

    Optional<WatchParty> findByPartyIdAndStatusNot(String partyId, PartyStatus status);

    List<WatchParty> findByStatusNotAndExpiresAtBefore(PartyStatus status, Instant now);

    @Transactional
    @Modifying
    @Query("UPDATE WatchParty p SET p.status = :status, p.endedAt = :endedAt WHERE p.partyId = :partyId")
    int endParty(@Param("partyId") String partyId,
                 @Param("status") PartyStatus status,
                 @Param("endedAt") Instant endedAt);

    @Transactional
    @Modifying
    @Query("UPDATE WatchParty p SET p.hostUserId = :newHost WHERE p.partyId = :partyId")
    int transferHost(@Param("partyId") String partyId, @Param("newHost") String newHost);

    @Transactional
    @Modifying
    @Query("UPDATE WatchParty p SET p.currentPositionSecs = :pos WHERE p.partyId = :partyId")
    int updatePosition(@Param("partyId") String partyId, @Param("pos") long pos);
}
