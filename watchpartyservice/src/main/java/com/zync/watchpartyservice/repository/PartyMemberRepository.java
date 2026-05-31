package com.zync.watchpartyservice.repository;

import com.zync.watchpartyservice.model.entity.PartyMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PartyMemberRepository extends JpaRepository<PartyMember, Long> {

    List<PartyMember> findByPartyIdAndActiveTrue(String partyId);

    Optional<PartyMember> findByPartyIdAndUserIdAndActiveTrue(String partyId, String userId);

    boolean existsByPartyIdAndUserIdAndActiveTrue(String partyId, String userId);

    int countByPartyIdAndActiveTrue(String partyId);

    @Query("SELECT m FROM PartyMember m WHERE m.partyId = :partyId AND m.active = true ORDER BY m.joinedAt ASC")
    List<PartyMember> findActiveOrderedByJoinTime(@Param("partyId") String partyId);

    @Transactional
    @Modifying
    @Query("UPDATE PartyMember m SET m.active = false, m.leftAt = :leftAt WHERE m.partyId = :partyId AND m.userId = :userId AND m.active = true")
    int deactivateMember(@Param("partyId") String partyId,
                         @Param("userId") String userId,
                         @Param("leftAt") Instant leftAt);

    @Transactional
    @Modifying
    @Query("UPDATE PartyMember m SET m.active = false, m.leftAt = :leftAt WHERE m.partyId = :partyId AND m.active = true")
    int deactivateAllMembers(@Param("partyId") String partyId, @Param("leftAt") Instant leftAt);
}
