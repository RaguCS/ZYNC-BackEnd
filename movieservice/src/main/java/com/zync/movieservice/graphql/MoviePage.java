package com.zync.movieservice.graphql;

import com.zync.movieservice.model.entity.Movie;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.data.domain.Page;

import java.util.List;

@Getter
@AllArgsConstructor
public class MoviePage {

    private final List<Movie> content;
    private final int page;
    private final int size;
    private final int totalElements;
    private final int totalPages;
    private final boolean hasNext;

    public static MoviePage from(Page<Movie> p, int pageNum, int pageSize) {
        return new MoviePage(
            p.getContent(),
            pageNum,
            pageSize,
            (int) p.getTotalElements(),
            p.getTotalPages(),
            p.hasNext()
        );
    }
}
