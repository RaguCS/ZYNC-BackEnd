package com.zync.movieservice.graphql;

import com.zync.movieservice.model.entity.Category;
import com.zync.movieservice.model.entity.Movie;
import com.zync.movieservice.model.entity.MovieCast;
import com.zync.movieservice.service.MovieQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.BatchMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class MovieGraphQLController {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    private final MovieQueryService movieQueryService;

    @QueryMapping
    public MoviePage movies(@Argument Integer page, @Argument Integer size) {
        return movieQueryService.getMovies(
            page != null ? page : DEFAULT_PAGE,
            clampSize(size)
        );
    }

    @QueryMapping
    public Movie movie(@Argument String id) {
        return movieQueryService.getMovie(id).orElse(null);
    }

    @QueryMapping
    public MoviePage searchMovies(@Argument String query, @Argument Integer page, @Argument Integer size) {
        return movieQueryService.searchMovies(
            query,
            page != null ? page : DEFAULT_PAGE,
            clampSize(size)
        );
    }

    @QueryMapping
    public List<Category> categories() {
        return movieQueryService.getCategories();
    }

    @QueryMapping
    public MoviePage moviesByCategory(@Argument String categoryId, @Argument Integer page, @Argument Integer size) {
        return movieQueryService.getMoviesByCategory(
            categoryId,
            page != null ? page : DEFAULT_PAGE,
            clampSize(size)
        );
    }

    @QueryMapping
    public MoviePage trendingMovies(@Argument Integer page, @Argument Integer size) {
        return movieQueryService.getTrendingMovies(
            page != null ? page : DEFAULT_PAGE,
            clampSize(size)
        );
    }

    @QueryMapping
    public MoviePage recommendations(@Argument String movieId, @Argument Integer page, @Argument Integer size) {
        return movieQueryService.getRecommendations(
            movieId,
            page != null ? page : DEFAULT_PAGE,
            clampSize(size)
        );
    }

    // DataLoader — batch-loads categories for all Movie objects in one query (prevents N+1)
    @BatchMapping(typeName = "Movie", field = "categories")
    public Map<Movie, List<Category>> movieCategories(List<Movie> movies) {
        return movieQueryService.getCategoriesForMovies(movies);
    }

    // DataLoader — batch-loads cast for all Movie objects in one query (prevents N+1)
    @BatchMapping(typeName = "Movie", field = "cast")
    public Map<Movie, List<MovieCast>> movieCast(List<Movie> movies) {
        return movieQueryService.getCastForMovies(movies);
    }

    private int clampSize(Integer size) {
        if (size == null) return DEFAULT_SIZE;
        return Math.min(Math.max(size, 1), MAX_SIZE);
    }
}
