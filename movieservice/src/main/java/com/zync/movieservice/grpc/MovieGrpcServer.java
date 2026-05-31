package com.zync.movieservice.grpc;

import com.zync.common.tracing.grpc.TraceServerInterceptor;
import com.zync.proto.movie.DashManifestResponse;
import com.zync.proto.movie.GetDashManifestRequest;
import com.zync.proto.movie.GetMovieRequest;
import com.zync.proto.movie.GetMoviesByIdsRequest;
import com.zync.proto.movie.GetMoviesByIdsResponse;
import com.zync.proto.movie.MovieResponse;
import com.zync.proto.movie.MovieServiceGrpc;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * gRPC server for MovieService (port 9083).
 * Exposes GetMovie, GetMoviesByIds, GetDashManifest RPCs.
 * Called by Streaming Service and User Service.
 */
@Component
@RequiredArgsConstructor
public class MovieGrpcServer {

    private static final Logger log = LoggerFactory.getLogger(MovieGrpcServer.class);

    private final MovieGrpcService movieGrpcService;
    private final TraceServerInterceptor traceInterceptor;

    @Value("${grpc.server.port:9083}")
    private int port;

    private Server server;

    @PostConstruct
    public void start() throws IOException {
        server = ServerBuilder.forPort(port)
            .intercept(traceInterceptor)
            .addService(new MovieServiceImpl())
            .build()
            .start();
        log.info("MovieService gRPC server started on port {}", port);
    }

    @PreDestroy
    public void stop() {
        if (server != null) {
            server.shutdown();
            log.info("MovieService gRPC server stopped");
        }
    }

    private class MovieServiceImpl extends MovieServiceGrpc.MovieServiceImplBase {

        @Override
        public void getMovie(GetMovieRequest request, StreamObserver<MovieResponse> observer) {
            String movieId = request.getMovieId();
            if (movieId == null || movieId.isBlank()) {
                observer.onError(Status.INVALID_ARGUMENT
                    .withDescription("movie_id is required")
                    .asRuntimeException());
                return;
            }

            movieGrpcService.getMovieProto(movieId).ifPresentOrElse(
                proto -> {
                    observer.onNext(proto);
                    observer.onCompleted();
                },
                () -> observer.onError(Status.NOT_FOUND
                    .withDescription("Movie not found: " + movieId)
                    .asRuntimeException())
            );
        }

        @Override
        public void getMoviesByIds(GetMoviesByIdsRequest request,
                                   StreamObserver<GetMoviesByIdsResponse> observer) {
            List<String> ids = request.getMovieIdsList();
            if (ids.isEmpty()) {
                observer.onNext(GetMoviesByIdsResponse.newBuilder().build());
                observer.onCompleted();
                return;
            }

            List<MovieResponse> movies = movieGrpcService.getMoviesProto(ids);
            observer.onNext(GetMoviesByIdsResponse.newBuilder()
                .addAllMovies(movies)
                .build());
            observer.onCompleted();
        }

        @Override
        public void getDashManifest(GetDashManifestRequest request,
                                    StreamObserver<DashManifestResponse> observer) {
            String movieId = request.getMovieId();
            if (movieId == null || movieId.isBlank()) {
                observer.onError(Status.INVALID_ARGUMENT
                    .withDescription("movie_id is required")
                    .asRuntimeException());
                return;
            }

            movieGrpcService.getDashManifestProto(movieId).ifPresentOrElse(
                proto -> {
                    observer.onNext(proto);
                    observer.onCompleted();
                },
                () -> observer.onError(Status.NOT_FOUND
                    .withDescription("Movie not found: " + movieId)
                    .asRuntimeException())
            );
        }
    }
}
