package com.zync.streamingservice.grpc;

import com.zync.proto.movie.DashManifestResponse;
import com.zync.proto.streaming.ManifestResponse;
import com.zync.proto.streaming.StreamTokenResponse;
import com.zync.proto.streaming.ValidateStreamTokenResponse;
import com.zync.streamingservice.service.StreamTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class StreamingGrpcService {

    private final StreamTokenService streamTokenService;
    private final MovieServiceGrpcClient movieServiceClient;

    @Value("${streaming.manifest.base-url:http://localhost/dash}")
    private String manifestBaseUrl;

    public StreamTokenResponse issuePartyToken(String userId, String movieId,
                                               String partyId, String tier) {
        com.zync.streamingservice.dto.response.StreamTokenResponse dto =
            streamTokenService.issueToken(userId, movieId, tier, partyId);

        return StreamTokenResponse.newBuilder()
            .setStreamToken(dto.getStreamToken())
            .setManifestUrl(dto.getManifestUrl())
            .setExpiresIn(dto.getExpiresIn())
            .build();
    }

    public ValidateStreamTokenResponse validateToken(String token) {
        Map<String, String> data = streamTokenService.validateToken(token);
        if (data.isEmpty()) {
            return ValidateStreamTokenResponse.newBuilder().setValid(false).build();
        }
        return ValidateStreamTokenResponse.newBuilder()
            .setValid(true)
            .setUserId(data.getOrDefault("userId", ""))
            .setMovieId(data.getOrDefault("movieId", ""))
            .setPartyId(data.getOrDefault("partyId", ""))
            .setTier(data.getOrDefault("tier", "FREE"))
            .build();
    }

    public ManifestResponse getMovieManifest(String movieId) {
        DashManifestResponse dash = movieServiceClient.getDashManifest(movieId);
        String manifestUrl  = buildManifestUrl(movieId, dash);
        int    durationSecs = dash != null ? dash.getDurationSecs() : 0;
        boolean isPremium   = dash != null && dash.getIsPremium();

        return ManifestResponse.newBuilder()
            .setMovieId(movieId)
            .setManifestUrl(manifestUrl)
            .setDurationSecs(durationSecs)
            .setIsPremium(isPremium)
            .build();
    }

    private String buildManifestUrl(String movieId, DashManifestResponse dash) {
        if (dash != null && !dash.getManifestPath().isBlank()) {
            return dash.getManifestPath();
        }
        return manifestBaseUrl + "/" + movieId + "/manifest.mpd";
    }
}
