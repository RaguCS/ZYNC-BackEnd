package com.zync.movieservice.service;

import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.movieservice.dto.request.CreateMovieRequest;
import com.zync.movieservice.dto.request.UpdateMovieRequest;
import com.zync.movieservice.dto.response.*;
import com.zync.movieservice.kafka.MovieEventPublisher;
import com.zync.movieservice.model.entity.Category;
import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.model.enums.MovieStatus;
import com.zync.movieservice.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminMovieService {

    private final MovieRepository movieRepository;
    private final CategoryRepository categoryRepository;
    private final MovieRatingRepository movieRatingRepository;
    private final MovieCacheService movieCacheService;
    private final MovieEventPublisher movieEventPublisher;

    @Transactional
    public MovieResponse createMovie(CreateMovieRequest req) {
        Set<Category> categories = resolveCategories(req.getCategoryIds());

        Movie movie = Movie.builder()
            .id("mov_" + UUID.randomUUID().toString().replace("-", ""))
            .title(req.getTitle())
            .description(req.getDescription())
            .releaseYear(req.getReleaseYear())
            .durationMins(req.getDurationMins())
            .contentRating(req.getContentRating())
            .posterUrl(req.getPosterUrl())
            .backdropUrl(req.getBackdropUrl())
            .trailerUrl(req.getTrailerUrl())
            .dashManifest(req.getDashManifest())
            .director(req.getDirector())
            .language(req.getLanguage())
            .isPremium(Boolean.TRUE.equals(req.getPremium()))
            .status(req.getStatus() != null ? req.getStatus() : MovieStatus.INACTIVE)
            .categories(categories)
            .build();

        movie = movieRepository.save(movie);
        movieEventPublisher.publishMovieAdded(movie.getId(), movie.getTitle(),
            movie.getStatus().name(), movie.isPremium());
        return MovieResponse.from(movie);
    }

    @Transactional
    public MovieResponse updateMovie(String id, UpdateMovieRequest req) {
        Movie movie = movieRepository.findById(id)
            .orElseThrow(() -> new ApiException(ErrorCode.MOVIE_NOT_FOUND, "Movie not found: " + id));

        if (req.getTitle() != null)         movie.setTitle(req.getTitle());
        if (req.getDescription() != null)   movie.setDescription(req.getDescription());
        if (req.getReleaseYear() != null)   movie.setReleaseYear(req.getReleaseYear());
        if (req.getDurationMins() != null)  movie.setDurationMins(req.getDurationMins());
        if (req.getContentRating() != null) movie.setContentRating(req.getContentRating());
        if (req.getPosterUrl() != null)     movie.setPosterUrl(req.getPosterUrl());
        if (req.getBackdropUrl() != null)   movie.setBackdropUrl(req.getBackdropUrl());
        if (req.getTrailerUrl() != null)    movie.setTrailerUrl(req.getTrailerUrl());
        if (req.getDashManifest() != null)  movie.setDashManifest(req.getDashManifest());
        if (req.getDirector() != null)      movie.setDirector(req.getDirector());
        if (req.getLanguage() != null)      movie.setLanguage(req.getLanguage());
        if (req.getPremium() != null)       movie.setPremium(req.getPremium());
        if (req.getStatus() != null)        movie.setStatus(req.getStatus());
        if (req.getCategoryIds() != null)   movie.setCategories(resolveCategories(req.getCategoryIds()));

        Movie saved = movieRepository.save(movie);
        movieCacheService.evict(id);
        movieEventPublisher.publishMovieUpdated(saved.getId(), saved.getTitle(),
            saved.getStatus().name(), saved.isPremium());
        return MovieResponse.from(saved);
    }

    @Transactional
    public void archiveMovie(String id) {
        Movie movie = movieRepository.findById(id)
            .orElseThrow(() -> new ApiException(ErrorCode.MOVIE_NOT_FOUND, "Movie not found: " + id));
        movie.setStatus(MovieStatus.ARCHIVED);
        movieRepository.save(movie);
        movieCacheService.evict(id);
        movieEventPublisher.publishMovieArchived(id);
    }

    @Transactional(readOnly = true)
    public MovieResponse getMovieForAdmin(String id) {
        Movie movie = movieRepository.findById(id)
            .orElseThrow(() -> new ApiException(ErrorCode.MOVIE_NOT_FOUND, "Movie not found: " + id));
        return MovieResponse.from(movie);
    }

    @Transactional(readOnly = true)
    public Page<Movie> getAllMovies(int page, int size) {
        return movieRepository.findAll(PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    public AdminAnalyticsResponse getAnalytics() {
        List<Movie> topViewed = movieRepository
            .findByStatusOrderByViewCountDesc(MovieStatus.ACTIVE, PageRequest.of(0, 5))
            .getContent();
        List<Movie> topRated = movieRepository
            .findByStatusOrderByAverageRatingDesc(MovieStatus.ACTIVE, PageRequest.of(0, 5))
            .getContent();
        Double avgRating = movieRatingRepository.getOverallAverageRating();

        return AdminAnalyticsResponse.builder()
            .totalMovies(movieRepository.count())
            .activeMovies(movieRepository.countByStatus(MovieStatus.ACTIVE))
            .inactiveMovies(movieRepository.countByStatus(MovieStatus.INACTIVE))
            .processingMovies(movieRepository.countByStatus(MovieStatus.PROCESSING))
            .premiumMovies(movieRepository.countPremiumMovies())
            .totalCategories(categoryRepository.count())
            .totalRatings(movieRatingRepository.count())
            .overallAverageRating(avgRating != null ? avgRating : 0.0)
            .topViewedMovies(topViewed.stream().map(MovieSummary::from).collect(Collectors.toList()))
            .topRatedMovies(topRated.stream().map(MovieSummary::from).collect(Collectors.toList()))
            .build();
    }

    @Transactional(readOnly = true)
    public List<AdminUserSummary> getUserActivity(int page, int size) {
        List<Object[]> rows = movieRatingRepository.findUserActivity(PageRequest.of(page, size));
        return rows.stream().map(row -> AdminUserSummary.builder()
            .userId((String) row[0])
            .ratingCount(((Number) row[1]).longValue())
            .averageRatingGiven(((Number) row[2]).doubleValue())
            .build()
        ).collect(Collectors.toList());
    }

    private Set<Category> resolveCategories(List<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) return new HashSet<>();
        List<Category> found = categoryRepository.findAllByIdIn(categoryIds);
        if (found.size() != categoryIds.size()) {
            Set<String> foundIds = found.stream().map(Category::getId).collect(Collectors.toSet());
            List<String> missing = categoryIds.stream().filter(id -> !foundIds.contains(id)).toList();
            throw new ApiException(ErrorCode.MOVIE_NOT_FOUND, "Categories not found: " + missing);
        }
        return new HashSet<>(found);
    }
}
