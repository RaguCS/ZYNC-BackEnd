# ZYNC Backend — Execution Plan

---

## 📊 Current State Assessment

| Service | Status | What Exists |
|---|---|---|
| **Auth Service** | ✅ Built | controller, dto, model, repository, service, grpc, security, tracing, config, exception |
| **User Service** | ✅ Built | controller, dto, model, repository, service, grpc, security, tracing, config, exception |
| **Chat Service** | ✅ Built | controller, dto, model, repository, service, grpc, security, tracing, config, exception |
| **Movie Service** | ✅ Built | GraphQL, Admin REST, gRPC, Hazelcast cache, Kafka producer |
| **Streaming Service** | ✅ Built | REST, gRPC, Nginx DASH, FFmpeg pipeline, Kafka producer/consumer |
| **Watch Party Service** | ❌ Empty shell | Only `WatchpartyserviceApplication.java` |
| **Notification Service** | ❌ Empty shell | Only application class |
| **API Gateway** | ❌ Not created | No module exists |
| **Eureka Server** | ❌ Not created | No module exists |
| **zync-proto** | ❓ Partial | Proto files exist inside individual services, not centralized |
| **zync-common** | ❌ Not created | Shared DTOs, exceptions, tracing utils not extracted |

**Bottom line:** ~40% of service code exists (3 of 7 services). 0% of infrastructure (Gateway, Eureka, Docker, Kafka, Observability).

---

## 🎯 Execution Order — Backend Only

Frontend comes after all backend phases are done. Each step below produces something **testable** before moving on.

---

### **PHASE 1 — Infrastructure Foundation (Do This First)**
> *Nothing works without this. No service can talk to another, no request can be routed, no event can flow.*

| # | Task | Depends On | Est. |
|---|---|---|---|
| 1.1 | **Create `zync-proto` shared Maven module** — consolidate all `.proto` files (auth.proto, user.proto, movie.proto, streaming.proto) into one module. All services depend on it for generated stubs. | Nothing | 2d |
| 1.2 | **Create `zync-common` shared module** — extract shared DTOs, custom exceptions (ApiException, ErrorResponse), tracing utilities (TraceFilter, MDC setup), and JWT utility classes that currently duplicate across auth/user/chat. | 1.1 | 2d |
| 1.3 | **Create Eureka Server module** (`zync-eureka`) — single instance, all 7 services register. Metadata tags for `user-domain` and `streaming-domain`. | Nothing | 1d |
| 1.4 | **Create API Gateway module** (`zync-gateway`) — Spring Cloud Gateway with: JWT validation filter (calls Auth via gRPC), rate limiting filter (Redis sliding window), trace injection filter, CORS filter, route config for all 7 services. | 1.1, 1.3 | 4d |
| 1.5 | **Docker Compose (dev)** — MySQL, Cassandra, Redis, Kafka (KRaft), Hazelcast, Eureka, Jaeger, Prometheus, Grafana. All infra in one `docker-compose.dev.yml`. | Nothing | 2d |
| 1.6 | **Kafka topic creation script** — Create all 10 topics (chat.messages, chat.mentions, user.events, party.events, streaming.events, notification.dlq, analytics.events, etc.) with correct partition counts. | 1.5 | 0.5d |
| 1.7 | **OpenTelemetry agent setup** — Add `-javaagent` flag to all services. Configure OTLP export to Jaeger. Verify traces flow end-to-end across Auth → User gRPC call. | 1.5 | 1d |
| 1.8 | **Redis key namespace setup** — Verify all Redis key patterns (auth:otp, auth:refresh, stream:token, party:state, rl:ip, rl:user) are documented and services use consistent prefixes. | 1.5 | 0.5d |

**✅ Checkpoint:** Eureka UI shows registered services. Gateway routes a request to Auth → Auth calls User via gRPC → trace visible in Jaeger.

---

### **PHASE 2 — Harden Existing Services (Auth + User + Chat)**
> *These 3 are built but need to be wired into the new infrastructure.*

| # | Task | Depends On | Est. |
|---|---|---|---|
| 2.1 | **Migrate Auth, User, Chat to use `zync-proto` and `zync-common`** — remove duplicated proto files and shared classes from each service. All gRPC stubs come from zync-proto. | Phase 1 | 2d |
| 2.2 | **Register all 3 services with Eureka** — add eureka client config, metadata tags, health checks. | 1.3 | 0.5d |
| 2.3 | **Verify Gateway routing** — Auth endpoints (`/auth/**`), User endpoints (`/users/**`), Chat endpoints (`/conversations/**`) all reachable through Gateway on port 8080. | 1.4, 2.2 | 1d |
| 2.4 | **Add Kafka producers to Auth + User** — Auth publishes `auth.events` (NEW_DEVICE_LOGIN), User publishes `user.events` (USER_REGISTERED, FRIEND_REQUEST_SENT, FRIEND_REQUEST_ACCEPTED). Chat Kafka already exists. | 1.6 | 2d |
| 2.5 | **Verify Chat Service** — Cassandra connected, Kafka events flowing, WebSocket STOMP working through Gateway, all 44 endpoints functional. | 2.3 | 1d |
| 2.6 | **Add Resilience4j circuit breakers** to Auth→User gRPC call, Chat→User gRPC call. Configure fallback strategies per the build plan. | 2.1 | 1d |

**✅ Checkpoint:** Full auth flow works through Gateway: register → OTP → login → JWT → fetch profile → send chat message. All visible in Jaeger trace.

---

### **PHASE 3 — Movie Service (New Build)**
> *Catalog is needed before streaming. This is the GraphQL service.*

| # | Task | Depends On | Est. |
|---|---|---|---|
| 3.1 | **MySQL schema** — movies, categories, movie_categories, cast_members, movie_cast, movie_ratings tables. FULLTEXT indexes on title+description. Composite indexes per build plan. | 1.5 | 1d |
| 3.2 | **JPA entities + repositories** — Movie, Category, CastMember, MovieRating. Use DTOs not entity projections. | 3.1 | 2d |
| 3.3 | **GraphQL schema + resolvers** — Query types (movies, movie, searchMovies, categories, moviesByCategory, trendingMovies, recommendations). DataLoaders for categories and cast to prevent N+1. | 3.2 | 4d |
| 3.4 | **Admin REST endpoints** — POST/PATCH/DELETE/GET `/admin/movies`, GET `/admin/analytics`, GET `/admin/users`, PATCH `/admin/users/:id/status`. Role-gated with `@PreAuthorize("hasRole('ADMIN')")`. | 3.2 | 2d |
| 3.5 | **gRPC server** — GetMovie, GetMoviesByIds, GetDashManifest (called by Streaming Service). | 3.2 | 1d |
| 3.6 | **Hazelcast cache** — movie metadata cache, 30 min TTL. Invalidate on admin update. | 3.2 | 1d |
| 3.7 | **Kafka producer** — publish `streaming.events` MOVIE_ADDED when admin creates a movie. | 3.4 | 0.5d |
| 3.8 | **Register with Eureka + Gateway routing** for `/movies/**`, `/graphql`, `/admin/**`. | 1.3, 1.4 | 0.5d |

**✅ Checkpoint:** GraphQL playground at `:8080/graphql` returns movies with categories and cast. Admin can CRUD movies.

---

### **PHASE 4 — Streaming Service (New Build)** ✅ COMPLETE
> *Depends on Movie Service for manifest URLs.*

| # | Task | Depends On | Status |
|---|---|---|---|
| 4.1 | **Supabase schema** — `stream_tokens` (tokenId, userId, movieId, partyId, tier, expiresAt, isRevoked) + `watch_progress` (userId, movieId, progressSecs, durationSecs, completed). Schema in `infra/supabase/streaming-schema.sql`. | 1.5 | ✅ |
| 4.2 | **REST endpoints** — POST `/stream/:movieId/token` (issue `stk_` token → Redis hash + PostgreSQL, 4h TTL), GET `/stream/validate` (Nginx auth_request — returns 200 + X-Auth-* headers or 401), GET/PATCH `/stream/:movieId/progress` (upsert, auto-complete at 95%). | 4.1 | ✅ |
| 4.3 | **gRPC server on port 9084** — IssuePartyToken (Watch Party), ValidateStreamToken, GetMovieManifest. Netty + TraceServerInterceptor. | 4.2 | ✅ |
| 4.4 | **gRPC client → Movie Service** — GetDashManifest before issuing token; checks ACTIVE status + premium gate; Resilience4j `movie-service-cb` circuit breaker + retry; graceful degradation (issue token with local URL if Movie Service down). | Phase 3 | ✅ |
| 4.5 | **Nginx configuration** — DASH segments served from `~/zync-media/dash/`; `auth_request /auth/validate-stream` on every segment; 30s auth cache per token; `.mpd` no-cache, init segments 24h, media segments 1h; CORS; Docker Compose service `nginx:1.27-alpine` port 80. See below for full details. | 4.2 | ✅ |
| 4.6 | **FFmpeg transcoding pipeline** — auto-trigger via `streaming.events` Kafka consumer (`MOVIE_ADDED`) + manual `POST /admin/stream/{movieId}/transcode`; feature-flagged (`zync.features.streaming.auto-transcode=false`); idempotent via `ConcurrentHashMap`; non-blocking via `process.onExit()`; cleanup on failure. See below for full details. | 4.5 | ✅ |
| 4.7 | **Kafka producer** — `STREAM_STARTED` / `STREAM_STOPPED` events on `streaming.events` topic; published on token issue and revoke; W3C trace propagation via `KafkaTracePropagator`. | 4.2 | ✅ |

**✅ Checkpoint:** Issue stream token via REST → Nginx serves DASH segments with token validation → progress saved every 30s.

---

#### Phase 4.5 — Nginx + DASH Detail

**Files:**
- `infra/nginx/conf.d/zync-streaming.conf` — full Nginx config
- `docker-compose.dev.yml` — `nginx` service added (port 80:80)

**Media directory layout** (`~/zync-media/` — auto-mounted by Colima/Lima):
```
~/zync-media/
├── videos/{movieId}/source.mp4        ← Place source here before transcoding
├── dash/{movieId}/manifest.mpd        ← FFmpeg output, served by Nginx
│              /init-0.mp4             ← Init segment (video)
│              /init-1.mp4             ← Init segment (audio)
│              /seg-00001-0.m4s        ← 4-second media segments
│              /...
└── logs/transcode-{movieId}.log       ← FFmpeg stdout/stderr
```

**Nginx auth flow:**
1. Client: `GET http://localhost/dash/{movieId}/seg-00001-0.m4s?token=stk_xxx`
2. Nginx: `auth_request /auth/validate-stream` (internal, cached 30s per token)
3. Streaming Service: `GET /stream/validate?token=stk_xxx` → 200 + `X-Auth-User-ID` / `X-Auth-Movie-ID` headers, or 401
4. Nginx: on 200 → serve segment; on 401 → 401 to client

**Cache headers per file type:**
- `.mpd` manifest: `Cache-Control: no-cache` (always fresh — playlist changes as segments are added)
- `init-*.mp4` init segments: `max-age=86400` (fixed for a movie's lifetime)
- `seg-*.m4s` media segments: `max-age=3600` (long-lived once written)

**Networking (Colima):** `extra_hosts: - "host.docker.internal:host-gateway"` in docker-compose — lets Nginx container reach Spring Boot on macOS host.

---

#### Phase 4.6 — FFmpeg + Transcoding Detail

**Trigger paths:**
| Path | How | Guard |
|------|-----|-------|
| Auto (Kafka) | `MOVIE_ADDED` event on `streaming.events` → `StreamingEventConsumer` | `zync.features.streaming.auto-transcode=true` |
| Manual (admin) | `POST /admin/stream/{movieId}/transcode` (requires `X-User-Role: ADMIN`) | Always available |

**To enable auto-transcoding:**
1. `brew install ffmpeg`
2. `mkdir -p ~/zync-media/videos/{movieId} && cp source.mp4 ~/zync-media/videos/{movieId}/source.mp4`
3. Set `zync.features.streaming.auto-transcode=true` in `streamingservice/application.properties`
4. Restart Streaming Service

**FFmpeg quality ladder (libx264/aac, seg_duration=4s, DASH format):**
| Quality | Resolution | Video bitrate | Audio bitrate | Profile |
|---------|-----------|--------------|--------------|---------|
| High | 1280×720 | 1500k | 128k | high |
| Medium | 854×480 | 800k | 96k | main |
| Low | 640×360 | 400k | 64k | baseline |

**Idempotency:** `ConcurrentHashMap.newKeySet()` (`inProgress` set) — duplicate requests for the same `movieId` are silently skipped while a job is running. A new job can start after completion.

**Failure handling:** `process.onExit().thenAccept()` callback — on non-zero exit code, `cleanupPartialOutput()` deletes all `.mpd`/`.m4s`/`.mp4` files so Nginx never serves corrupt output.

**Movie ID convention:** `mov_` + 32 hex chars (36 chars total — fits `@Column(length=36)` with no schema change). Enables `movieId.startsWith("mov_")` guard in admin endpoint.

**Helper script:** `infra/scripts/transcode.sh <movieId>` — same FFmpeg command, with pre-flight checks (ffmpeg installed, source exists). Use for manual one-off transcoding without the Spring service.

---

### **PHASE 5 — Watch Party Service (New Build — Most Complex)**
> *Depends on User Service (validate members), Streaming Service (party stream tokens).*

| # | Task | Depends On | Est. |
|---|---|---|---|
| 5.1 | **MySQL schema** — watch_parties, party_members tables. | 1.5 | 0.5d |
| 5.2 | **Redis state design** — `party:{id}:state` hash, `party:{id}:members` set, `party:{id}:lock` distributed lock (SETNX, 500ms TTL). | 1.5 | 1d |
| 5.3 | **REST endpoints** — POST `/party` (create), POST `/party/:id/join`, POST `/party/:id/leave`, GET `/party/:id`, PATCH `/party/:id/host/:userId`, DELETE `/party/:id/members/:userId` (kick), DELETE `/party/:id` (end), GET `/party/:id/stream-token`. | 5.1, 5.2 | 3d |
| 5.4 | **WebSocket STOMP sync engine** — Client→Server: PLAY, PAUSE, SEEK. Server→All: broadcast with serverTime for drift correction. COUNTDOWN events (3, 2, 1). | 5.3 | 4d |
| 5.5 | **Host management** — auto-reassign on disconnect (earliest joined member), HOST_CHANGED broadcast, KICKED event to individual user queue. | 5.4 | 2d |
| 5.6 | **gRPC clients** — call User Service (ValidateMembers, GetUserProfiles), call Streaming Service (IssuePartyToken). | Phase 2, Phase 4 | 2d |
| 5.7 | **Kafka producer** — publish `party.events` (PARTY_INVITE_SENT, PARTY_STARTED). | 5.3 | 0.5d |
| 5.8 | **Room expiration** — scheduled job checks `expires_at`, auto-ends parties, cleans Redis keys. | 5.2 | 1d |

**✅ Checkpoint:** Create room → invite friend → both join → host plays/pauses/seeks → all members sync within <200ms drift.

---

### **PHASE 6 — Notification Service (New Build)**
> *Pure Kafka consumer. No REST, no gRPC server. Last because it depends on all other services' events.*

| # | Task | Depends On | Est. |
|---|---|---|---|
| 6.1 | **MySQL schema** — notifications, notification_preferences tables. | 1.5 | 0.5d |
| 6.2 | **Kafka consumers** — Listen on `user.events`, `party.events`, `chat.mentions`, `chat.messages`, `streaming.events`, `auth.events`. Route each event type to the right handler. | All Kafka producers | 3d |
| 6.3 | **Notification channels** — In-app (save to DB), push (FCM or mock), email (SMTP or mock). Respect user preferences + quiet hours. | 6.1 | 2d |
| 6.4 | **Dead letter queue** — Failed notifications go to `notification.dlq`. Retry consumer picks them up with exponential backoff. | 6.2 | 1d |
| 6.5 | **Trace propagation** — Extract `traceparent` from Kafka record headers, attach to MDC so notification processing logs connect to the original request trace. | 1.7 | 0.5d |

**✅ Checkpoint:** Send a friend request → Notification Service consumes `user.events` → saves in-app notification → visible in Jaeger as continuation of original trace.

---

### **PHASE 7 — Cross-Cutting Hardening**
> *Everything works individually. Now make it production-grade.*

| # | Task | Depends On | Est. |
|---|---|---|---|
| 7.1 | **Resilience4j on ALL gRPC clients** — circuit breakers, retries with exponential backoff, fallback strategies per the build plan's table. | All phases | 2d |
| 7.2 | **Prometheus metrics** — expose JVM, HTTP latency, gRPC duration, Kafka lag, DB pool, active WS connections, active watch parties. | All phases | 1d |
| 7.3 | **Grafana dashboards** — one per service + one system-wide overview. | 7.2 | 1d |
| 7.4 | **MySQL query tuning** — EXPLAIN every heavy query (movie search, friend list, watch history join). Add missing indexes. | All phases | 2d |
| 7.5 | **End-to-end integration tests** — full user journey: register → login → browse → stream → create party → chat → receive notification. | All phases | 3d |
| 7.6 | **Load testing** — k6 or Gatling scripts for streaming token issuance, chat message throughput, watch party join concurrency. | 7.5 | 2d |

**✅ Checkpoint:** All circuit breakers tested in OPEN state with correct fallbacks. Grafana shows all services green. No slow queries.

---

## 📌 Execution Summary

| Phase | What | Est. Duration |
|---|---|---|
| **Phase 1** | Infrastructure (Eureka, Gateway, Docker, Kafka, Tracing) | ✅ COMPLETE |
| **Phase 2** | Harden Auth + User + Chat (integrate with infra) | ✅ COMPLETE |
| **Phase 3** | Movie Service (GraphQL + Admin + Hazelcast) | ✅ COMPLETE |
| **Phase 4** | Streaming Service (DASH + Nginx + FFmpeg) | ✅ COMPLETE |
| **Phase 5** | Watch Party Service (WebSocket sync + Redis state) | **~2 weeks** |
| **Phase 6** | Notification Service (Kafka consumers) | **~1 week** |
| **Phase 7** | Resilience, Metrics, Query Tuning, Testing | **~2 weeks** |
| | **Total backend** | **~12 weeks** |

---

## ⚡ Where to Start Right Now

**Phase 1, Task 1.1 → `zync-proto` module.**

This is the foundation. Every service's gRPC communication depends on this shared module. Until this exists, no new service can call another. Create the module, consolidate all `.proto` files, verify stubs generate cleanly, then move to Eureka → Gateway → Docker Compose.

The order is: **plumbing first, services second, polish last.**
