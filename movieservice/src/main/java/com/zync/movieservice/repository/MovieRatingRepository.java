package com.zync.movieservice.repository;

import com.zync.movieservice.model.entity.MovieRating;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface MovieRatingRepository extends JpaRepository<MovieRating, String> {

    Page<MovieRating> findByMovieIdOrderByCreatedAtDesc(String movieId, Pageable pageable);

    Optional<MovieRating> findByMovieIdAndUserId(String movieId, String userId);

    boolean existsByMovieIdAndUserId(String movieId, String userId);

    long countByMovieId(String movieId);

    @Query("SELECT COALESCE(AVG(r.rating), 0) FROM MovieRating r WHERE r.movieId = :movieId")
    BigDecimal calculateAverageRating(@Param("movieId") String movieId);

    @Query("SELECT COALESCE(AVG(r.rating), 0) FROM MovieRating r")
    Double getOverallAverageRating();

    // Returns [userId, count, avgRating] tuples — used by admin user activity endpoint
    @Query("SELECT r.userId, COUNT(r), AVG(r.rating) FROM MovieRating r GROUP BY r.userId ORDER BY COUNT(r) DESC")
    List<Object[]> findUserActivity(org.springframework.data.domain.Pageable pageable);
}
