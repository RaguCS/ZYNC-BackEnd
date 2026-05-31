package com.zync.movieservice.repository;

import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.model.enums.MovieStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface MovieRepository extends JpaRepository<Movie, String> {

    Page<Movie> findByStatus(MovieStatus status, Pageable pageable);

    Page<Movie> findByStatusAndIsPremium(MovieStatus status, boolean isPremium, Pageable pageable);

    Page<Movie> findByStatusOrderByViewCountDesc(MovieStatus status, Pageable pageable);

    Page<Movie> findByStatusOrderByAverageRatingDesc(MovieStatus status, Pageable pageable);

    List<Movie> findAllByIdIn(Collection<String> ids);

    @Query("SELECT DISTINCT m FROM Movie m JOIN m.categories c WHERE c.id = :categoryId AND m.status = :status")
    Page<Movie> findByCategoryIdAndStatus(
        @Param("categoryId") String categoryId,
        @Param("status") MovieStatus status,
        Pageable pageable
    );

    @Query("SELECT DISTINCT m FROM Movie m JOIN m.categories c " +
           "WHERE c.id IN (SELECT c2.id FROM Movie mv JOIN mv.categories c2 WHERE mv.id = :movieId) " +
           "AND m.id != :movieId AND m.status = 'ACTIVE'")
    Page<Movie> findRecommendations(@Param("movieId") String movieId, Pageable pageable);

    // JPQL text search — H2-compatible fallback used in dev profile
    @Query("SELECT m FROM Movie m WHERE m.status = com.zync.movieservice.model.enums.MovieStatus.ACTIVE " +
           "AND (LOWER(m.title) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(m.description) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<Movie> searchByText(@Param("query") String query, Pageable pageable);

    // PostgreSQL full-text search — only works with Supabase (not H2 dev)
    @Query(
        value = "SELECT * FROM movies WHERE status = 'ACTIVE' " +
                "AND to_tsvector('english', COALESCE(title, '') || ' ' || COALESCE(description, '')) " +
                "@@ plainto_tsquery('english', :query)",
        countQuery = "SELECT count(*) FROM movies WHERE status = 'ACTIVE' " +
                     "AND to_tsvector('english', COALESCE(title, '') || ' ' || COALESCE(description, '')) " +
                     "@@ plainto_tsquery('english', :query)",
        nativeQuery = true
    )
    Page<Movie> searchByFullText(@Param("query") String query, Pageable pageable);

    long countByStatus(MovieStatus status);

    // Eager-load categories via JOIN FETCH — used by gRPC server to avoid LazyInitializationException
    @Query("SELECT DISTINCT m FROM Movie m LEFT JOIN FETCH m.categories WHERE m.id = :id")
    java.util.Optional<Movie> findByIdWithCategories(@Param("id") String id);

    @Query("SELECT DISTINCT m FROM Movie m LEFT JOIN FETCH m.categories WHERE m.id IN :ids")
    List<Movie> findAllWithCategoriesByIdIn(@Param("ids") Collection<String> ids);

    @Query("SELECT COUNT(m) FROM Movie m WHERE m.isPremium = true")
    long countPremiumMovies();

    @Modifying
    @Query("UPDATE Movie m SET m.viewCount = m.viewCount + 1 WHERE m.id = :id")
    void incrementViewCount(@Param("id") String id);

    @Modifying
    @Query("UPDATE Movie m SET m.averageRating = :avgRating, m.totalRatings = :totalRatings WHERE m.id = :id")
    void updateRatingStats(@Param("id") String id, @Param("avgRating") java.math.BigDecimal avgRating, @Param("totalRatings") int totalRatings);
}
