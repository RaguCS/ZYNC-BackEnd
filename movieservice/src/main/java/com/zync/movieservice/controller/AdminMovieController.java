package com.zync.movieservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.movieservice.dto.request.CreateMovieRequest;
import com.zync.movieservice.dto.request.UpdateMovieRequest;
import com.zync.movieservice.dto.response.MovieResponse;
import com.zync.movieservice.dto.response.MovieSummary;
import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.service.AdminMovieService;
import jakarta.validation.Valid;
import lombok.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

// All routes guarded by AdminAuthInterceptor (X-User-Role: ADMIN required)
@RestController
@RequestMapping("/admin/movies")
@RequiredArgsConstructor
public class AdminMovieController {

    private final AdminMovieService adminMovieService;

    @PostMapping
    public ResponseEntity<ApiResponse<MovieResponse>> createMovie(
        @Valid @RequestBody CreateMovieRequest req,
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok(adminMovieService.createMovie(req), requestId));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<MovieListResult>> listMovies(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        Page<Movie> result = adminMovieService.getAllMovies(page, size);
        List<MovieSummary> content = result.getContent().stream()
            .map(MovieSummary::from).collect(Collectors.toList());
        MovieListResult data = new MovieListResult(
            content, page, size, result.getTotalElements(), result.getTotalPages()
        );
        return ResponseEntity.ok(ApiResponse.ok(data, requestId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<MovieResponse>> getMovie(
        @PathVariable String id,
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(adminMovieService.getMovieForAdmin(id), requestId));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<MovieResponse>> updateMovie(
        @PathVariable String id,
        @RequestBody UpdateMovieRequest req,
        @RequestHeader(value = "X-Request-ID", required = false) String requestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(adminMovieService.updateMovie(id, req), requestId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archiveMovie(@PathVariable String id) {
        adminMovieService.archiveMovie(id);
        return ResponseEntity.noContent().build();
    }

    @Getter @AllArgsConstructor
    public static class MovieListResult {
        private List<MovieSummary> movies;
        private int page;
        private int size;
        private long totalElements;
        private int totalPages;
    }
}
