package com.zync.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.time.Instant;
import java.util.List;

/**
 * Paginated response envelope for cursor-based pagination.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PaginatedResponse<T> {
    private boolean success;
    private List<T> data;
    private ApiResponse.PaginationMeta pagination;
    private ApiResponse.Meta meta;

    public static <T> PaginatedResponse<T> of(List<T> data, String cursor, int limit,
                                                boolean hasMore, String nextCursor, String requestId) {
        return PaginatedResponse.<T>builder()
                .success(true)
                .data(data)
                .pagination(ApiResponse.PaginationMeta.builder()
                        .cursor(cursor).limit(limit)
                        .hasMore(hasMore).nextCursor(nextCursor)
                        .build())
                .meta(ApiResponse.Meta.builder()
                        .requestId(requestId)
                        .timestamp(Instant.now())
                        .version("v1")
                        .build())
                .build();
    }
}

