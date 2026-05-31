package com.zync.common.exception;

import com.zync.common.dto.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Global exception handler shared across all ZYNC services.
 * Returns error responses matching the ZYNC API envelope:
 * <pre>
 * {
 *   "success": false,
 *   "data": null,
 *   "error": { "code": "...", "message": "..." },
 *   "meta":  { "requestId": "...", "timestamp": "...", "version": "v1" }
 * }
 * </pre>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse<Object>> handleApiException(ApiException ex, HttpServletRequest request) {
        ErrorCode code = ex.getErrorCode();
        String requestId = request.getHeader("X-Request-ID");

        Map<String, String> errorBody = new LinkedHashMap<>();
        errorBody.put("code", code.name());
        errorBody.put("message", ex.getDetail() != null ? ex.getDetail() : code.getDefaultMessage());

        return ResponseEntity.status(code.getHttpStatus())
                .header("X-API-Version", "v1")
                .header("X-Request-ID", requestId != null ? requestId : "")
                .body(ApiResponse.builder()
                        .success(false).data(null).error(errorBody)
                        .meta(ApiResponse.Meta.builder()
                                .requestId(requestId).timestamp(Instant.now()).version("v1").build())
                        .build());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String requestId = request.getHeader("X-Request-ID");
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining(", "));

        Map<String, String> errorBody = new LinkedHashMap<>();
        errorBody.put("code", "VALIDATION_ERROR");
        errorBody.put("message", "Validation failed — " + details);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .header("X-API-Version", "v1")
                .body(ApiResponse.builder()
                        .success(false).data(null).error(errorBody)
                        .meta(ApiResponse.Meta.builder()
                                .requestId(requestId).timestamp(Instant.now()).version("v1").build())
                        .build());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        String requestId = request.getHeader("X-Request-ID");

        Map<String, String> errorBody = new LinkedHashMap<>();
        errorBody.put("code", "UNAUTHORIZED");
        errorBody.put("message", "Missing required header: " + ex.getHeaderName());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header("X-API-Version", "v1")
                .body(ApiResponse.builder()
                        .success(false).data(null).error(errorBody)
                        .meta(ApiResponse.Meta.builder()
                                .requestId(requestId).timestamp(Instant.now()).version("v1").build())
                        .build());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleGeneral(Exception ex, HttpServletRequest request) {
        String requestId = request.getHeader("X-Request-ID");
        log.error("Unhandled exception [requestId={}]: {}", requestId, ex.getMessage(), ex);

        Map<String, String> errorBody = new LinkedHashMap<>();
        errorBody.put("code", "INTERNAL_ERROR");
        errorBody.put("message", "An unexpected error occurred");

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header("X-API-Version", "v1")
                .body(ApiResponse.builder()
                        .success(false).data(null).error(errorBody)
                        .meta(ApiResponse.Meta.builder()
                                .requestId(requestId).timestamp(Instant.now()).version("v1").build())
                        .build());
    }
}

