package com.zync.movieservice.dto.response;

import com.zync.movieservice.model.entity.Category;
import lombok.*;

import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CategoryResponse {

    private String id;
    private String name;
    private String slug;
    private String description;
    private String iconUrl;
    private boolean active;
    private Instant createdAt;

    public static CategoryResponse from(Category c) {
        return CategoryResponse.builder()
            .id(c.getId())
            .name(c.getName())
            .slug(c.getSlug())
            .description(c.getDescription())
            .iconUrl(c.getIconUrl())
            .active(c.isActive())
            .createdAt(c.getCreatedAt())
            .build();
    }
}
