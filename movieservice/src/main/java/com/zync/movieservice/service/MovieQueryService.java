package com.zync.movieservice.service;

import com.zync.common.config.FeatureFlags;
import com.zync.movieservice.graphql.MoviePage;
import com.zync.movieservice.model.entity.Category;
import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.model.entity.MovieCast;
import com.zync.movieservice.model.enums.MovieStatus;
import com.zync.movieservice.repository.CategoryRepository;
import com.zync.movieservice.repository.MovieCastRepository;
import com.zync.movieservice.repository.MovieRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MovieQueryService {

    private final MovieRepository movieRepository;
    private final CategoryRepository categoryRepository;
    private final MovieCastRepository movieCastRepository;
    private final FeatureFlags featureFlags;

    public MoviePage getMovies(int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Movie> result = movieRepository.findByStatus(MovieStatus.ACTIVE, pageable);
        return MoviePage.from(result, page, size);
    }

    public Optional<Movie> getMovie(String id) {
        return movieRepository.findById(id)
            .filter(m -> m.getStatus() == MovieStatus.ACTIVE);
    }

    public MoviePage searchMovies(String query, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Movie> result = featureFlags.getDatabase().isUseRealDb()
            ? movieRepository.searchByFullText(query, pageable)
            : movieRepository.searchByText(query, pageable);
        return MoviePage.from(result, page, size);
    }

    public List<Category> getCategories() {
        return categoryRepository.findByIsActiveTrueOrderByNameAsc();
    }

    public MoviePage getMoviesByCategory(String categoryId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Movie> result = movieRepository.findByCategoryIdAndStatus(categoryId, MovieStatus.ACTIVE, pageable);
        return MoviePage.from(result, page, size);
    }

    public MoviePage getTrendingMovies(int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Movie> result = movieRepository.findByStatusOrderByViewCountDesc(MovieStatus.ACTIVE, pageable);
        return MoviePage.from(result, page, size);
    }

    public MoviePage getRecommendations(String movieId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Movie> result = movieRepository.findRecommendations(movieId, pageable);
        return MoviePage.from(result, page, size);
    }

    // Batch load categories for a list of Movie objects — called by @BatchMapping
    public Map<Movie, List<Category>> getCategoriesForMovies(List<Movie> movies) {
        List<String> movieIds = movies.stream().map(Movie::getId).toList();
        List<Object[]> rows = categoryRepository.findCategoriesWithMovieId(movieIds);

        Map<String, List<Category>> byMovieId = new HashMap<>();
        for (Object[] row : rows) {
            String movieId = (String) row[0];
            Category cat = (Category) row[1];
            byMovieId.computeIfAbsent(movieId, k -> new ArrayList<>()).add(cat);
        }

        Map<Movie, List<Category>> result = new HashMap<>();
        for (Movie m : movies) {
            result.put(m, byMovieId.getOrDefault(m.getId(), List.of()));
        }
        return result;
    }

    // Batch load cast for a list of Movie objects — called by @BatchMapping
    public Map<Movie, List<MovieCast>> getCastForMovies(List<Movie> movies) {
        List<String> movieIds = movies.stream().map(Movie::getId).toList();
        List<MovieCast> allCast = movieCastRepository.findAllByMovieIdIn(movieIds);

        Map<String, List<MovieCast>> byMovieId = allCast.stream()
            .collect(Collectors.groupingBy(MovieCast::getMovieId));

        Map<Movie, List<MovieCast>> result = new HashMap<>();
        for (Movie m : movies) {
            result.put(m, byMovieId.getOrDefault(m.getId(), List.of()));
        }
        return result;
    }
}
