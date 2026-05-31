package com.zync.movieservice.dto.event;

import com.zync.movieservice.model.enums.MovieEventType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MovieEvent {
    private MovieEventType eventType;
    private String movieId;
    private String title;
    private String status;
    private boolean isPremium;
    private Instant occurredAt;
}
