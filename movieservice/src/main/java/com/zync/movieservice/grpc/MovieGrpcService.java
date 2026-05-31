package com.zync.movieservice.grpc;

import com.zync.movieservice.model.entity.Category;
import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.repository.MovieRepository;
import com.zync.movieservice.service.MovieCacheService;
import com.zync.proto.movie.DashManifestResponse;
import com.zync.proto.movie.MovieResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Transactional service layer for gRPC handlers.
 * Builds proto responses inside the transaction so lazy collections
 * are accessible without LazyInitializationException.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MovieGrpcService {

    private static final Logger log = LoggerFactory.getLogger(MovieGrpcService.class);

    private final MovieRepository movieRepository;
    private final MovieCacheService movieCacheService;

    public Optional<MovieResponse> getMovieProto(String id) {
        MovieResponse cached = movieCacheService.get(id);
        if (cached != null) {
            log.debug("Cache hit for movie {}", id);
            return Optional.of(cached);
        }
        return movieRepository.findByIdWithCategories(id)
            .map(movie -> {
                MovieResponse proto = toMovieProto(movie);
                movieCacheService.put(id, proto);
                return proto;
            });
    }

    public List<MovieResponse> getMoviesProto(List<String> ids) {
        return movieRepository.findAllWithCategoriesByIdIn(ids)
            .stream()
            .map(this::toMovieProto)
            .toList();
    }

    public Optional<DashManifestResponse> getDashManifestProto(String id) {
        return movieRepository.findById(id).map(m ->
            DashManifestResponse.newBuilder()
                .setMovieId(m.getId())
                .setManifestPath(m.getDashManifest() != null ? m.getDashManifest() : "")
                .setIsPremium(m.isPremium())
                .setStatus(m.getStatus().name())
                .setDurationSecs(m.getDurationMins() != null ? m.getDurationMins() * 60 : 0)
                .build()
        );
    }

    private MovieResponse toMovieProto(Movie m) {
        List<String> categoryNames = m.getCategories().stream()
            .map(Category::getName)
            .toList();

        return MovieResponse.newBuilder()
            .setId(m.getId())
            .setTitle(m.getTitle())
            .setDescription(m.getDescription() != null ? m.getDescription() : "")
            .setReleaseYear(m.getReleaseYear() != null ? m.getReleaseYear() : 0)
            .setDurationSecs(m.getDurationMins() != null ? m.getDurationMins() * 60 : 0)
            .setRating(m.getContentRating() != null ? m.getContentRating() : "")
            .setLanguage(m.getLanguage() != null ? m.getLanguage() : "")
            .setThumbnailUrl(m.getPosterUrl() != null ? m.getPosterUrl() : "")
            .setBannerUrl(m.getBackdropUrl() != null ? m.getBackdropUrl() : "")
            .setTrailerUrl(m.getTrailerUrl() != null ? m.getTrailerUrl() : "")
            .setDashManifest(m.getDashManifest() != null ? m.getDashManifest() : "")
            .setStatus(m.getStatus().name())
            .setIsPremium(m.isPremium())
            .setAvgRating(m.getAverageRating().doubleValue())
            .setViewCount(m.getViewCount())
            .addAllCategories(categoryNames)
            .setCreatedAt(m.getCreatedAt() != null ? m.getCreatedAt().toEpochMilli() : 0)
            .build();
    }
}
