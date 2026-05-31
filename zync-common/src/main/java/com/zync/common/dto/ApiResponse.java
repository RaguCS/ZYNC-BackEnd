package com.zync.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.time.Instant;

/**
 * Standard API response envelope used by all ZYNC services.
 *
 * <pre>
 * {
 *   "success": true,
 *   "data": { ... },
 *   "error": null,
 *   "meta": { "requestId": "...", "timestamp": "...", "version": "v1" }
 * }
 * </pre>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ApiResponse<T> {
    private boolean success;
    private T data;
    private Object error;
    private Meta meta;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Meta {
        private String requestId;
        private Instant timestamp;
        private String version;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PaginationMeta {
        private String cursor;
        private int limit;
        private boolean hasMore;
        private String nextCursor;
    }

    /** Convenience factory for success responses. */
    public static <T> ApiResponse<T> ok(T data, String requestId) {
        return ApiResponse.<T>builder()
                .success(true)
                .data(data)
                .meta(Meta.builder()
                        .requestId(requestId)
                        .timestamp(Instant.now())
                        .version("v1")
                        .build())
                .build();
    }

    /** Convenience factory for error responses. */
    public static <T> ApiResponse<T> error(Object error, String requestId) {
        return ApiResponse.<T>builder()
                .success(false)
                .error(error)
                .meta(Meta.builder()
                        .requestId(requestId)
                        .timestamp(Instant.now())
                        .version("v1")
                        .build())
                .build();
    }
}

