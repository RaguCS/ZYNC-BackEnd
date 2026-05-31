package com.zync.streamingservice.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.kafka.KafkaTraceExtractor;
import com.zync.streamingservice.service.TranscodingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes streaming.events published by Movie Service.
 *
 * On MOVIE_ADDED:
 *   - If zync.features.streaming.auto-transcode=true AND source video exists:
 *     triggers FFmpeg transcoding asynchronously.
 *   - If flag is false: logs the event but does nothing (manual transcode required).
 *
 * To enable auto-transcoding:
 *   1. brew install ffmpeg
 *   2. mkdir -p ~/zync-media/videos/{movieId} && cp source.mp4 there
 *   3. Set zync.features.streaming.auto-transcode=true in application.properties
 *   4. Restart the Streaming Service
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StreamingEventConsumer {

    private final FeatureFlags featureFlags;
    private final TranscodingService transcodingService;
    private final KafkaTraceExtractor traceExtractor;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "streaming.events", groupId = "streaming-service-group")
    public void onStreamingEvent(ConsumerRecord<String, String> record) {
        traceExtractor.extract(record);

        try {
            JsonNode event = objectMapper.readTree(record.value());
            String eventType = event.path("eventType").asText("");
            String movieId   = event.path("movieId").asText("");

            log.debug("Received streaming.events: type={} movieId={}", eventType, movieId);

            if ("MOVIE_ADDED".equals(eventType)) {
                handleMovieAdded(movieId, event);
            }
        } catch (Exception e) {
            log.error("Failed to process streaming.events record offset={}: {}",
                record.offset(), e.getMessage(), e);
        }
    }

    private void handleMovieAdded(String movieId, JsonNode event) {
        if (movieId.isBlank()) {
            log.warn("MOVIE_ADDED event received with blank movieId — skipping");
            return;
        }

        if (!featureFlags.getStreaming().isAutoTranscode()) {
            log.info("MOVIE_ADDED received for movie={} — auto-transcode is OFF. " +
                "Trigger manually via POST /admin/stream/{}/transcode", movieId, movieId);
            return;
        }

        if (transcodingService.isTranscoding(movieId)) {
            log.info("MOVIE_ADDED received for movie={} — already transcoding, skipping", movieId);
            return;
        }

        if (!transcodingService.sourceExists(movieId)) {
            log.warn("MOVIE_ADDED received for movie={} — source video not found at " +
                "~/zync-media/videos/{}/source.mp4. Transcoding skipped.", movieId, movieId);
            return;
        }

        log.info("MOVIE_ADDED received for movie={} — auto-transcode ON, starting FFmpeg", movieId);
        transcodingService.startTranscoding(movieId);
    }
}
