package com.zync.streamingservice.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs FFmpeg transcoding as a background OS process.
 *
 * Input:  {mediaBasePath}/videos/{movieId}/source.mp4
 * Output: {mediaBasePath}/dash/{movieId}/manifest.mpd  + segment files
 * Log:    {mediaBasePath}/logs/transcode-{movieId}.log
 *
 * Idempotency: a concurrent request for the same movieId is silently skipped
 * if transcoding is already in progress. A new run can start after completion.
 */
@Slf4j
@Service
public class TranscodingService {

    @Value("${streaming.media.base-path:${user.home}/zync-media}")
    private String mediaBasePath;

    // Tracks movie IDs currently being transcoded — prevents duplicate runs
    private final Set<String> inProgress = ConcurrentHashMap.newKeySet();

    public boolean isTranscoding(String movieId) {
        return inProgress.contains(movieId);
    }

    public boolean sourceExists(String movieId) {
        return Files.exists(sourcePath(movieId));
    }

    @Async
    public void startTranscoding(String movieId) {
        if (!inProgress.add(movieId)) {
            log.info("Transcoding already in progress for movie={} — skipping duplicate request", movieId);
            return;
        }

        try {
            Path source   = sourcePath(movieId);
            Path outputDir = outputDir(movieId);
            Path manifest  = outputDir.resolve("manifest.mpd");
            Path logFile   = logPath(movieId);

            if (!Files.exists(source)) {
                log.error("Transcoding skipped — source not found: {}", source);
                return;
            }

            Files.createDirectories(outputDir);
            Files.createDirectories(logFile.getParent());

            log.info("Transcoding started: movie={} source={}", movieId, source);

            List<String> command = buildFfmpegCommand(source, manifest);
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            pb.redirectOutput(logFile.toFile());

            Process process = pb.start();

            // Non-blocking callback — transcoding runs independently of Spring thread pool
            process.onExit().thenAccept(p -> {
                inProgress.remove(movieId);
                if (p.exitValue() == 0) {
                    log.info("Transcoding complete: movie={} manifest={}", movieId, manifest);
                } else {
                    log.error("Transcoding FAILED: movie={} exitCode={} log={}",
                        movieId, p.exitValue(), logFile);
                    // Clean up partial output so Nginx doesn't serve corrupt files
                    cleanupPartialOutput(outputDir);
                }
            });

        } catch (IOException e) {
            inProgress.remove(movieId);
            log.error("Failed to start transcoding process for movie={}: {}", movieId, e.getMessage(), e);
        }
    }

    private List<String> buildFfmpegCommand(Path source, Path manifest) {
        return List.of(
            "ffmpeg", "-y", "-i", source.toString(),
            // Three video streams, three matching audio streams
            "-map", "0:v", "-map", "0:v", "-map", "0:v",
            "-map", "0:a", "-map", "0:a", "-map", "0:a",
            // Codec
            "-c:v", "libx264", "-c:a", "aac",
            // Quality 0 — 1080p/720p (1280×720 @ 1500k)
            "-b:v:0", "1500k", "-s:v:0", "1280x720", "-profile:v:0", "high",    "-b:a:0", "128k",
            // Quality 1 — 480p (854×480 @ 800k)
            "-b:v:1", "800k",  "-s:v:1", "854x480",  "-profile:v:1", "main",    "-b:a:1", "96k",
            // Quality 2 — 360p (640×360 @ 400k)
            "-b:v:2", "400k",  "-s:v:2", "640x360",  "-profile:v:2", "baseline", "-b:a:2", "64k",
            // DASH options
            "-use_timeline", "1", "-use_template", "1",
            "-seg_duration", "4",
            "-init_seg_name", "init-$RepresentationID$.mp4",
            "-media_seg_name", "seg-$Number%05d$-$RepresentationID$.m4s",
            "-adaptation_sets", "id=0,streams=v id=1,streams=a",
            "-f", "dash", manifest.toString()
        );
    }

    private void cleanupPartialOutput(Path outputDir) {
        try {
            if (Files.exists(outputDir)) {
                Files.walk(outputDir)
                    .filter(p -> p.toString().endsWith(".mpd")
                              || p.toString().endsWith(".m4s")
                              || p.toString().endsWith(".mp4"))
                    .forEach(p -> {
                        try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                    });
            }
        } catch (IOException e) {
            log.warn("Could not clean up partial transcode output: {}", e.getMessage());
        }
    }

    private Path sourcePath(String movieId) {
        return Paths.get(mediaBasePath, "videos", movieId, "source.mp4");
    }

    private Path outputDir(String movieId) {
        return Paths.get(mediaBasePath, "dash", movieId);
    }

    private Path logPath(String movieId) {
        return Paths.get(mediaBasePath, "logs", "transcode-" + movieId + ".log");
    }
}
