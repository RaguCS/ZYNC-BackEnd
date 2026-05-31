package com.zync.movieservice.repository;

import com.zync.movieservice.model.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CategoryRepository extends JpaRepository<Category, String> {

    List<Category> findByIsActiveTrueOrderByNameAsc();

    Optional<Category> findBySlug(String slug);

    boolean existsBySlug(String slug);

    boolean existsByName(String name);

    List<Category> findAllByIdIn(Collection<String> ids);

    @Query("SELECT c FROM Movie m JOIN m.categories c WHERE m.id = :movieId AND c.isActive = true")
    List<Category> findByMovieId(@Param("movieId") String movieId);

    @Query("SELECT c FROM Movie m JOIN m.categories c WHERE m.id IN :movieIds AND c.isActive = true")
    List<Category> findByMovieIdIn(@Param("movieIds") Collection<String> movieIds);

    // Returns [movieId, Category] tuples — used by DataLoader batch resolver
    @Query("SELECT m.id, c FROM Movie m JOIN m.categories c WHERE m.id IN :movieIds AND c.isActive = true")
    List<Object[]> findCategoriesWithMovieId(@Param("movieIds") Collection<String> movieIds);
}
