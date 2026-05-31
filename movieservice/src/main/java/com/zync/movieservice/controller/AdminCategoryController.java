package com.zync.movieservice.controller;

import com.zync.common.dto.ApiResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.movieservice.dto.request.CreateCategoryRequest;
import com.zync.movieservice.dto.response.CategoryResponse;
import com.zync.movieservice.model.entity.Category;
import com.zync.movieservice.repository.CategoryRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/categories")
@RequiredArgsConstructor
public class AdminCategoryController {

    private final CategoryRepository categoryRepository;

    @PostMapping
    public ResponseEntity<ApiResponse<CategoryResponse>> create(
            @Valid @RequestBody CreateCategoryRequest req,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        Category category = Category.builder()
            .id(UUID.randomUUID().toString())
            .name(req.getName())
            .slug(req.getSlug())
            .description(req.getDescription())
            .iconUrl(req.getIconUrl())
            .isActive(true)
            .build();
        return ResponseEntity.ok(ApiResponse.ok(CategoryResponse.from(categoryRepository.save(category)), requestId));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<CategoryResponse>>> list(
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        List<CategoryResponse> result = categoryRepository.findAll()
            .stream().map(CategoryResponse::from).toList();
        return ResponseEntity.ok(ApiResponse.ok(result, requestId));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ApiResponse<CategoryResponse>> update(
            @PathVariable String id,
            @RequestBody CreateCategoryRequest req,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        Category cat = categoryRepository.findById(id)
            .orElseThrow(() -> new ApiException(ErrorCode.MOVIE_NOT_FOUND, "Category not found: " + id));
        if (req.getName() != null)        cat.setName(req.getName());
        if (req.getSlug() != null)        cat.setSlug(req.getSlug());
        if (req.getDescription() != null) cat.setDescription(req.getDescription());
        if (req.getIconUrl() != null)     cat.setIconUrl(req.getIconUrl());
        return ResponseEntity.ok(ApiResponse.ok(CategoryResponse.from(categoryRepository.save(cat)), requestId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable String id) {
        Category cat = categoryRepository.findById(id)
            .orElseThrow(() -> new ApiException(ErrorCode.MOVIE_NOT_FOUND, "Category not found: " + id));
        cat.setActive(false);
        categoryRepository.save(cat);
        return ResponseEntity.noContent().build();
    }
}
