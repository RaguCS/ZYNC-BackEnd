package com.zync.movieservice.repository;

import com.zync.movieservice.model.entity.MovieCast;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MovieCastRepository extends JpaRepository<MovieCast, String> {

    List<MovieCast> findByMovieIdOrderByCastOrderAsc(String movieId);

    boolean existsByMovieIdAndCastMemberId(String movieId, String castMemberId);

    Optional<MovieCast> findByMovieIdAndCastMemberId(String movieId, String castMemberId);

    void deleteByMovieIdAndCastMemberId(String movieId, String castMemberId);

    // Batch-load for DataLoader (N+1 prevention in GraphQL)
    @Query("SELECT mc FROM MovieCast mc JOIN FETCH mc.castMember WHERE mc.movie.id IN :movieIds ORDER BY mc.movie.id, mc.castOrder ASC")
    List<MovieCast> findAllByMovieIdIn(@Param("movieIds") Collection<String> movieIds);
}
