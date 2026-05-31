package com.zync.movieservice.service;

import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.map.IMap;
import com.zync.proto.movie.MovieResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Cache-aside wrapper for movie metadata using Hazelcast IMap<String, byte[]>.
 * Serializes/deserializes proto bytes directly — no extra serialization framework needed.
 * Gracefully degrades if Hazelcast is unavailable (null instance → cache disabled).
 */
@Service
public class MovieCacheService {

    private static final Logger log = LoggerFactory.getLogger(MovieCacheService.class);
    private static final String MAP_NAME = "movie-metadata";
    private static final long TTL_MINUTES = 30;

    @Autowired(required = false)
    private HazelcastInstance hazelcast;

    public MovieResponse get(String movieId) {
        if (hazelcast == null) return null;
        try {
            IMap<String, byte[]> map = hazelcast.getMap(MAP_NAME);
            byte[] bytes = map.get(movieId);
            if (bytes == null) return null;
            return MovieResponse.parseFrom(bytes);
        } catch (Exception e) {
            log.warn("Hazelcast get failed for movie {}: {}", movieId, e.getMessage());
            return null;
        }
    }

    public void put(String movieId, MovieResponse proto) {
        if (hazelcast == null) return;
        try {
            IMap<String, byte[]> map = hazelcast.getMap(MAP_NAME);
            map.put(movieId, proto.toByteArray(), TTL_MINUTES, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.warn("Hazelcast put failed for movie {}: {}", movieId, e.getMessage());
        }
    }

    public void evict(String movieId) {
        if (hazelcast == null) return;
        try {
            hazelcast.getMap(MAP_NAME).remove(movieId);
        } catch (Exception e) {
            log.warn("Hazelcast evict failed for movie {}: {}", movieId, e.getMessage());
        }
    }
}
