package com.zync.movieservice.repository;

import com.zync.movieservice.model.entity.CastMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface CastMemberRepository extends JpaRepository<CastMember, String> {

    List<CastMember> findByNameContainingIgnoreCase(String name);

    List<CastMember> findAllByIdIn(Collection<String> ids);
}
