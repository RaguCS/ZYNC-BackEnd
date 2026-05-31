# ZYNC Backend

> A Netflix-style socialized streaming platform — watch movies, chat with friends, and host synchronized watch parties.

![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0.5-green)
![gRPC](https://img.shields.io/badge/gRPC-1.71.0-blue)
![Kafka](https://img.shields.io/badge/Kafka-3.9-red)
![License](https://img.shields.io/badge/License-Proprietary-lightgrey)

---

## Table of Contents

- [Architecture Overview](#architecture-overview)
- [Tech Stack & Rationale](#tech-stack--rationale)
- [Project Structure](#project-structure)
- [Service-by-Service Breakdown](#service-by-service-breakdown)
- [Shared Modules](#shared-modules)
- [Inter-Service Communication](#inter-service-communication)
- [Docker Infrastructure](#docker-infrastructure)
- [Database Architecture](#database-architecture)
- [Security](#security)
- [Feature Flags (Centralized Configuration)](#feature-flags-centralized-configuration)
- [Observability Stack](#observability-stack)
- [Kafka Event-Driven Architecture](#kafka-event-driven-architecture)
- [Getting Started](#getting-started)
- [API Reference](#api-reference)

---

## Architecture Overview

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           CLIENTS (Web / Mobile)                         │
└────────────────────────────────────┬────────────────────────────────────┘
                                     │ HTTPS
                              ┌──────▼──────┐
                              │   Gateway   │ :8080
                              │  (WebFlux)  │
                              └──────┬──────┘
                                     │ lb:// (Eureka)
          ┌──────────┬───────────┬───┴────┬──────────┬──────────┬──────────┐
          ▼          ▼           ▼        ▼          ▼          ▼          ▼
     ┌────────┐ ┌────────┐ ┌────────┐ ┌───────┐ ┌────────┐ ┌────────┐ ┌────────┐
     │  Auth  │ │  User  │ │  Chat  │ │ Movie │ │Stream- │ │ Watch  │ │Notifi- │
     │ :8081  │ │ :8082  │ │ :8086  │ │ :8083 │ │  ing   │ │ Party  │ │cation  │
     │gRPC    │ │gRPC    │ │gRPC    │ │gRPC   │ │ :8084  │ │ :8085  │ │ :8087  │
     │ :9081  │ │ :9082  │ │ :9086  │ │ :9083 │ │gRPC    │ │gRPC    │ │        │
     └───┬────┘ └────────┘ └───┬────┘ └───────┘ │ :9084  │ │ :9085  │ └───┬────┘
         │                      │                └────────┘ └────────┘     │
         │    gRPC              │    gRPC              gRPC                 │
         └──────► User ◄───────┘    Streaming ──► Movie                   │
                                    WatchParty ──► User + Streaming        │
                                                                           │
    ┌──────────────────── Kafka (async events) ────────────────────────────┘
    │
    ▼
┌────────────────────────────────────────────────────────────────────────────┐
│  Supabase (PostgreSQL)  │  Astra DB (Cassandra)  │  Redis  │  Hazelcast  │
└────────────────────────────────────────────────────────────────────────────┘
```

All services register with **Eureka** for discovery. The **Gateway** routes all external HTTP traffic. Services communicate internally via **gRPC** (synchronous) and **Kafka** (asynchronous events). Every request carries a **W3C Traceparent** header propagated across HTTP, gRPC, Kafka, and WebSocket boundaries.

---

## Tech Stack & Rationale

| Technology | Role | Why We Chose It |
|---|---|---|
| **Java 25 + Spring Boot 4.x** | Application framework | Mature ecosystem, excellent observability support, virtual threads ready |
| **gRPC (Protobuf)** | Synchronous inter-service calls | 10× faster than REST for internal traffic; strict contracts via `.proto` files; bi-directional streaming; native code generation |
| **Apache Kafka (KRaft)** | Asynchronous event bus | Decouples services; guaranteed delivery; replay capability; handles spikes without backpressure on producers |
| **Spring Cloud Gateway (WebFlux)** | API Gateway | Non-blocking, high-throughput edge proxy; built-in rate limiting + circuit breaking; Eureka-aware load balancing |
| **Netflix Eureka** | Service discovery | Dynamic registration; no DNS changes for scaling; health-aware routing; works with Spring Cloud out of the box |
| **Supabase (PostgreSQL 17)** | Primary RDBMS | Managed cloud Postgres; schemas per service for logical isolation; ACID transactions for user/auth/movie data |
| **DataStax Astra (Cassandra)** | Time-series store | Sub-millisecond writes at scale; optimized for append-heavy chat messages; automatic TTL expiration |
| **Redis 7** | Cache + rate limiting + real-time state | Sub-ms reads; Lua scripting for atomic operations; pub/sub for presence; TTL-based key expiration |
| **Hazelcast 5.5** | Distributed cache (movies) | Near-cache for movie catalog hot reads; avoids Redis single-point bottleneck for high-read workloads |
| **Nginx** | DASH segment CDN | Static file serving at millions req/s; auth_request subrequest for token validation; zero-copy sendfile |
| **OpenTelemetry + Jaeger** | Distributed tracing | Auto-instrumentation (zero-code); W3C standard; traces span HTTP→gRPC→Kafka→DB in one view |
| **Prometheus + Grafana** | Metrics & dashboards | Pull-based scraping (no agent overhead); PromQL for alerting; Grafana for visualization + Jaeger integration |
| **Resilience4j** | Fault tolerance | Circuit breakers prevent cascade failures; retry with exponential backoff; time limiters for SLA enforcement |
| **GraphQL (Spring for GraphQL)** | Movie catalog API | Flexible queries — clients fetch exactly the fields they need; reduces over-fetching for mobile clients |
| **WebSocket (STOMP)** | Real-time chat + watch party sync | Full-duplex; low-latency message delivery; built-in subscription model via STOMP protocol |
| **Lombok** | Boilerplate reduction | `@Data`, `@Builder`, `@RequiredArgsConstructor` eliminate 80% of Java verbosity |
| **Colima** | Container runtime (macOS) | Lightweight Docker-compatible runtime; lower memory footprint than Docker Desktop |

---

## Project Structure

```
ZYNC-BackEnd/
├── zync-proto/                    Shared gRPC Protobuf definitions
├── zync-common/                   Shared library (security, tracing, DTOs, config)
├── zync-eureka/                   Service discovery server
├── zync-gateway/                  API Gateway (single entry point)
├── authservice/                   Authentication & authorization
├── userservice/                   User profiles & contacts
├── chatservice/                   Real-time messaging (WebSocket + dual DB)
├── movieservice/                  Movie catalog (GraphQL + REST)
├── streamingservice/              DASH video streaming
├── watchpartyservice/             Synchronized watch parties
├── notificationandcacheservice/   Kafka consumer → notifications
├── zync-e2e-tests/               End-to-end integration test suite
├── infra/                         Infrastructure configs & scripts
│   ├── kafka/                     Topic creation scripts
│   ├── prometheus/                Scrape configuration
│   ├── grafana/                   Dashboard JSON + datasource provisioning
│   ├── nginx/                     DASH serving config
│   ├── supabase/                  Schema SQL migrations
│   ├── astra/                     Cassandra schema + secure bundle
│   ├── otel/                      OpenTelemetry agent config
│   ├── k6/                        Load test scripts
│   └── scripts/                   Utility scripts
├── docker-compose.dev.yml         Local infrastructure containers
├── start-dev.sh                   One-command full stack launcher
├── zync-features.yml              Feature flag reference document
└── pom.xml                        Parent Maven POM (multi-module)
```

---

## Service-by-Service Breakdown

### 1. Auth Service (`:8081` / gRPC `:9081`)

**Purpose:** Handles user registration, login, JWT issuance, token refresh, OTP verification, logout, and device management.

**Workflow:**
1. Client sends `POST /auth/register` with email, password, platform
2. Auth Service hashes password (BCrypt), stores credentials in `zync_auth` schema
3. Calls **User Service via gRPC** (`CreateUser`) to initialize the user profile
4. Issues JWT (access token, 15min) + refresh token (7 days, stored in Redis)
5. Publishes `USER_REGISTERED` event to `auth.events` Kafka topic
6. Notification Service consumes the event → sends welcome notification

**Key Components:**
- `JwtTokenProvider` — signs/verifies RS256 JWTs with configurable expiry
- `RefreshTokenService` — Redis-backed refresh token lifecycle (issue, rotate, revoke)
- `OtpService` — 6-digit OTP generation, Redis storage (5min TTL), email stub
- `UserServiceGrpcClient` — Resilience4j-wrapped gRPC client to User Service
- `AuthEventPublisher` — async Kafka producer for `auth.events`

**Database:** Supabase PostgreSQL (`zync_auth` schema) — `users_auth`, `refresh_tokens`, `devices`

---

### 2. User Service (`:8082` / gRPC `:9082`)

**Purpose:** Manages user profiles, display names, avatars, privacy settings, contacts/friends, and user search.

**Workflow:**
1. Profile created via gRPC from Auth Service during registration
2. Clients update profile via `PUT /users/me` (display name, avatar, bio)
3. Friend system: send request → accept/reject → contacts list
4. User search: trigram-indexed `ILIKE` across username + display name
5. Publishes `PROFILE_UPDATED`, `FRIEND_REQUEST_SENT` to `user.events`

**Key Components:**
- `UserGrpcService` — serves `CreateUser`, `GetUser`, `GetUsersByIds` to other services
- `ContactService` — friend request lifecycle (PENDING → ACCEPTED / REJECTED / BLOCKED)
- `UserSearchService` — paginated search with GIN trigram indexes

**Database:** Supabase PostgreSQL (`zync_user` schema) — `users`, `contacts`

---

### 3. Chat Service (`:8086` / gRPC `:9086`)

**Purpose:** Real-time messaging with WebSocket (STOMP), conversations (DM + group + channel), typing indicators, read receipts, reactions, polls, message search.

**Workflow:**
1. Client connects via WebSocket (`/ws`) with JWT → STOMP session established
2. Client subscribes to `/topic/conversation/{id}` for live messages
3. `POST /conversations/{id}/messages` → saved to Postgres + **dual-written to Cassandra** (after commit)
4. STOMP broadcast to all subscribers of that conversation
5. Kafka publish to `chat.messages` → consumed by Notification Service
6. Typing: client sends to `/app/typing` → broadcast via Redis pub/sub (5s TTL)

**Dual-Database Architecture:**
- **PostgreSQL (Supabase):** Conversations, members, polls — relational, JPA-managed
- **Cassandra (Astra DB):** Messages, read receipts, reactions — time-series, high-throughput append

The Cassandra write happens in a `TransactionSynchronization.afterCommit()` hook, ensuring it only persists if the Postgres transaction commits. Cassandra failures are logged but don't fail the HTTP request (Postgres is source of truth).

**Key Components:**
- `WebSocketConfig` — STOMP over SockJS configuration
- `MessageService` — send/edit/delete with dual-write
- `TypingService` — Redis-backed ephemeral typing state
- `ConversationService` — create DM/group/channel, manage members
- `UserServiceGrpcClient` — fetches sender metadata for message enrichment

**Database:** PostgreSQL (`zync_chat`) + Cassandra (`zync_chat` keyspace)

---

### 4. Movie Service (`:8083` / gRPC `:9083`)

**Purpose:** Movie catalog management with GraphQL for flexible client queries and REST admin endpoints for content management.

**Workflow:**
1. Admin adds movie via `POST /admin/movies` (title, description, genres, cast, etc.)
2. Movie stored in Postgres, cached in **Hazelcast** (30min TTL)
3. Kafka event `MOVIE_ADDED` published to `streaming.events`
4. Clients query via **GraphQL**: `query { movies(page:0, size:20) { content { id title } } }`
5. Streaming Service calls **gRPC** `GetDashManifest` to get movie metadata
6. Recommendations: JPQL query based on shared categories

**Key Components:**
- `MovieGraphQLController` — GraphQL resolvers for queries + mutations
- `MovieAdminController` — REST CRUD for admin operations
- `MovieGrpcService` — serves `GetMovie`, `GetDashManifest` to Streaming Service
- `HazelcastCacheConfig` — `movie-cache` IMap with 30min TTL, 1000 entry max
- `MovieEventPublisher` — Kafka producer for `streaming.events`

**Database:** Supabase PostgreSQL (`zync_movie` schema) — `movies`, `categories`, `movie_categories`, `cast_members`, `movie_cast`, `movie_ratings`

---

### 5. Streaming Service (`:8084` / gRPC `:9084`)

**Purpose:** DASH video streaming — token-gated access, progress tracking, stream session management, and FFmpeg transcoding orchestration.

**Workflow:**
1. Client requests stream token: `POST /stream/{movieId}/token`
2. Service validates movie exists (gRPC → Movie Service), checks concurrent stream limit (max 3 per user via Redis)
3. Issues `stk_*` token stored in Redis (4hr TTL)
4. Client passes token to Nginx: `GET /dash/{movieId}/manifest.mpd?token=stk_xxx`
5. Nginx sends `auth_request` to Streaming Service → validates token → allows/denies
6. Client reports progress: `PUT /stream/{movieId}/progress` → Redis + Postgres

**Key Components:**
- `StreamTokenService` — issues/validates/revokes stream tokens (Redis-backed)
- `WatchProgressService` — tracks position per user per movie
- `MovieServiceGrpcClient` — fetches movie metadata + manifest paths
- `TranscodeService` — FFmpeg subprocess management (source.mp4 → DASH segments)
- `NginxAuthController` — `/internal/auth` endpoint for Nginx subrequest auth

**Database:** Supabase PostgreSQL (`zync_streaming` schema) — `stream_sessions`, `watch_progress`
**Cache:** Redis (`stream:token:*`, `stream:active:*`, `stream:progress:*`)

---

### 6. Watch Party Service (`:8085` / gRPC `:9085`)

**Purpose:** Synchronized watch parties — host creates a party, invites friends, all members see playback in sync (play/pause/seek propagated in real-time).

**Workflow:**
1. Host creates party: `POST /party` with `movieId`, `invitedUserIds`, `maxMembers`
2. Service validates users exist (gRPC → User Service) and movie is streamable (gRPC → Streaming Service)
3. Party state stored in **Redis** (`party:{id}:state`, `party:{id}:members`)
4. Members join via `POST /party/{id}/join` → WebSocket subscription to `/topic/party/{id}`
5. Host sends playback commands (play/pause/seek) via STOMP → broadcast to all members
6. State reconciliation every 5s: server pushes authoritative state to drift-correct clients
7. Party auto-expires after 6 hours (Redis TTL) or when host ends it

**Key Components:**
- `PartyService` — create/join/leave/end lifecycle
- `PartyStateService` — Redis-backed playback state (position, playing, host)
- `PartyWebSocketController` — STOMP message handling for sync commands
- `PartySessionRegistry` — tracks active STOMP sessions per party (metrics)
- `UserServiceGrpcClient` / `StreamingServiceGrpcClient` — validation calls

**Database:** Supabase PostgreSQL (`zync_party` schema) — `watch_parties`, `party_members`
**State:** Redis (`party:*`)

---

### 7. Notification Service (`:8087`)

**Purpose:** Kafka consumer that listens to all service events and dispatches notifications (in-app, push stub, email stub) based on user preferences.

**Workflow:**
1. Consumes from `auth.events`, `user.events`, `chat.messages`, `chat.mentions`, `streaming.events`, `party.events`
2. Routes each event type to the appropriate handler (e.g., `FRIEND_REQUEST_SENT` → notify target user)
3. Checks `NotificationPreference` (creates default if missing)
4. Saves `Notification` entity (in-app) to Postgres
5. Push/email delivery are log stubs (ready for FCM/SES integration)
6. Failed processing → `notification.dlq` (dead letter queue)

**Key Components:**
- `AuthEventProcessor` — handles `USER_REGISTERED`, `NEW_DEVICE_LOGIN`, `PASSWORD_CHANGED`
- `UserEventProcessor` — handles `FRIEND_REQUEST_SENT`, `FRIEND_REQUEST_ACCEPTED`
- `ChatEventProcessor` — handles `NEW_MESSAGE`, `MENTION`
- `PartyEventProcessor` — handles `PARTY_INVITE`, `PARTY_STARTED`
- `NotificationDispatchService` — central routing + preference check
- `NotificationController` — REST API for fetching/marking notifications

**Database:** Supabase PostgreSQL (`zync_notification` schema) — `notifications`, `notification_preferences`

---

## Shared Modules

### `zync-proto` — Protocol Buffer Definitions

**Why it exists:** Single source of truth for all inter-service gRPC contracts. Every service that uses gRPC depends on this module. When you change a `.proto` file, all dependent services get the updated stubs on next build.

**Contents:**
```
zync-proto/src/main/proto/
├── auth.proto        AuthService (OTP verification, token validation)
├── user.proto        UserService (CreateUser, GetUser, GetUsersByIds)
├── movie.proto       MovieService (GetMovie, GetDashManifest)
└── streaming.proto   StreamingService (ValidateStreamToken)
```

**Build:** Maven `protobuf-maven-plugin` generates Java stubs into `target/generated-sources/protobuf/`. Services import them as a dependency:
```xml
<dependency>
    <groupId>com.zync</groupId>
    <artifactId>zync-proto</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

---

### `zync-common` — Shared Library

**Why it exists:** Eliminates code duplication across 7 services. Contains cross-cutting concerns that every service needs: security, tracing, error handling, configuration.

**Package layout:**
```
com.zync.common/
├── config/
│   ├── FeatureFlags.java           @ConfigurationProperties — all feature toggles
│   ├── FeatureFlagLogger.java      Prints active flags on startup
│   ├── GrpcServerConfig.java       Shared gRPC server bootstrap
│   └── ApiVersionInterceptor.java  Adds X-Api-Version header to responses
├── dto/
│   ├── ApiResponse<T>              Standard REST response wrapper
│   └── PaginatedResponse<T>        Paginated list wrapper
├── exception/
│   ├── ApiException.java           Custom exception with ErrorCode
│   ├── ErrorCode.java              Enum of all error codes
│   └── GlobalExceptionHandler.java @ControllerAdvice — unified error responses
├── security/
│   ├── JwtAuthFilter.java          JWT extraction + validation filter
│   ├── JwtUtil.java                JWT parse/verify utility
│   ├── SecurityHeadersFilter.java  X-Content-Type-Options, HSTS, CSP, etc.
│   ├── RequestSizeLimitFilter.java Rejects oversized request bodies
│   ├── BruteForceProtectionFilter.java  Redis-backed login rate limiting
│   └── AdminIpWhitelistFilter.java Restricts /admin/** by IP
├── tracing/
│   ├── TracingFilter.java          Generates/propagates W3C traceparent
│   ├── TraceContext.java           Immutable trace context holder
│   ├── TraceIdGenerator.java       Generates 128-bit trace IDs
│   ├── Traced.java                 @Traced annotation for method-level spans
│   ├── TracedAspect.java           AOP aspect that processes @Traced
│   ├── grpc/
│   │   ├── TraceClientInterceptor  Injects trace into outbound gRPC metadata
│   │   └── TraceServerInterceptor  Extracts trace from inbound gRPC metadata
│   ├── kafka/
│   │   ├── KafkaTracePropagator    Injects trace into Kafka record headers
│   │   └── KafkaTraceExtractor     Extracts trace from Kafka record headers
│   └── websocket/
│       └── WebSocketTraceInterceptor  Propagates trace through STOMP frames
├── metrics/
│   └── grpc/MetricsClientInterceptor  Timer metric on all outbound gRPC calls
└── resilience/
    └── CircuitBreakerEventLogger   Logs CB state transitions (CLOSED→OPEN→HALF_OPEN)
```

Every service includes `zync-common` as a Maven dependency and uses `@ComponentScan(basePackages = {"com.zync.{service}", "com.zync.common"})` to pick up its beans.

---

### `zync-eureka` — Service Discovery

**Why it exists:** Services register themselves on startup and discover each other without hardcoded URLs. When a service scales to N instances, the Gateway and gRPC clients automatically load-balance across them.

**Port:** `8761`  
**Dashboard:** http://localhost:8761 (admin/admin)

---

### `zync-gateway` — API Gateway

**Why it exists:** Single entry point for all client traffic. Handles routing, rate limiting, CORS, JWT pre-validation, and load balancing via Eureka.

**Port:** `8080`  
**Technology:** Spring Cloud Gateway (reactive WebFlux)

**Routes:**
| Path Pattern | Target Service |
|---|---|
| `/auth/**` | Auth Service |
| `/users/**` | User Service |
| `/conversations/**`, `/ws/**` | Chat Service |
| `/graphql`, `/admin/movies/**` | Movie Service |
| `/stream/**`, `/admin/stream/**` | Streaming Service |
| `/party/**` | Watch Party Service |
| `/notifications/**` | Notification Service |

---

### `zync-e2e-tests` — Integration Tests

**Why it exists:** Validates the full user journey across all 7 services running together. Pure HTTP-based (REST Assured + JUnit 5), no Spring context — tests hit live services on their ports.

**Journey:** Register → Login → Browse Movies → Issue Stream Token → Create Watch Party → Chat → Verify Notification

```bash
mvn -pl zync-e2e-tests verify
```

---

## Inter-Service Communication

### gRPC (Synchronous)

```
Auth Service  ──gRPC──▶  User Service        (CreateUser during registration)
Chat Service  ──gRPC──▶  User Service        (GetUser, GetUsersByIds for message enrichment)
Streaming     ──gRPC──▶  Movie Service       (GetDashManifest for stream setup)
Watch Party   ──gRPC──▶  User Service        (Validate invited users exist)
Watch Party   ──gRPC──▶  Streaming Service   (Validate movie is streamable)
```

Every gRPC client is wrapped with:
- **Circuit Breaker** (Resilience4j) — opens after 50% failure rate over 5 calls, 30s recovery
- **Retry** — 3 attempts with exponential backoff (200ms × 2)
- **Time Limiter** — 5s timeout per call
- **Trace Propagation** — `TraceClientInterceptor` injects traceparent into gRPC metadata
- **Metrics** — `MetricsClientInterceptor` records `grpc.client.duration` timer

### Kafka (Asynchronous)

| Topic | Partitions | Retention | Publishers | Consumers |
|---|---|---|---|---|
| `auth.events` | 3 | 30 days | Auth Service | Notification |
| `user.events` | 3 | 30 days | User Service | Notification |
| `chat.messages` | 6 | 7 days | Chat Service | Notification |
| `chat.mentions` | 3 | 7 days | Chat Service | Notification |
| `chat.typing` | 3 | 1 min | Chat Service | (ephemeral) |
| `streaming.events` | 3 | 7 days | Movie + Streaming | Notification |
| `party.events` | 3 | 7 days | Watch Party | Notification |
| `notification.dlq` | 3 | 30 days | Notification | (manual review) |

All Kafka producers are `@Async` fire-and-forget. Trace context is propagated via `KafkaTracePropagator` headers.

---

## Docker Infrastructure

All infrastructure runs in containers via **Colima** (Docker-compatible runtime for macOS). Databases (PostgreSQL, Cassandra) are cloud-hosted — **not** containerized.

```bash
docker compose -f docker-compose.dev.yml up -d
```

### Containers

| Container | Image | Port | Purpose |
|---|---|---|---|
| `zync-redis` | `redis:7-alpine` | 6379 | Caching, rate limiting, session/token store, real-time state |
| `zync-kafka` | `apache/kafka:3.9.0` | 9092 | Event bus (KRaft mode — no Zookeeper dependency) |
| `zync-hazelcast` | `hazelcast/hazelcast:5.5` | 5701 | Movie metadata distributed cache |
| `zync-jaeger` | `jaegertracing/all-in-one` | 16686, 4317, 4318 | Distributed tracing collector + UI |
| `zync-prometheus` | `prom/prometheus:v3.2.1` | 9090 | Metrics scraping + storage (7d retention) |
| `zync-grafana` | `grafana/grafana:11.5.2` | 3000 | Dashboards + alerting (admin/admin) |
| `zync-nginx` | `nginx:1.27-alpine` | 80 | DASH video segment serving + token auth gate |

### Why Each Container

- **Redis** — Sub-millisecond reads for hot data (tokens, party state, typing indicators). Chosen over Memcached for its data structure support (Sets for active streams, Hashes for state, Lists for chat buffers) and built-in TTL expiration.

- **Kafka (KRaft)** — Eliminates Zookeeper complexity. Single-broker dev mode with auto-topic creation. Provides guaranteed at-least-once delivery for event-driven workflows (notifications, analytics).

- **Hazelcast** — Near-cache for movie catalog. Separates read-heavy movie queries from Redis to prevent cache contention. Distributed across JVM processes with automatic cluster formation.

- **Jaeger** — Collects OpenTelemetry traces via OTLP (gRPC :4317). Provides service dependency maps, trace search, and span-level analysis. All-in-one mode stores traces in memory (dev only).

- **Prometheus** — Pull-based metrics from all 9 services' `/actuator/prometheus` endpoints. Exemplar storage enabled for trace-to-metric correlation. 7-day retention with TSDB.

- **Grafana** — 8 pre-provisioned dashboards (one per service + system overview). Auto-loads from `infra/grafana/provisioning/`. Connected to both Prometheus and Jaeger datasources.

- **Nginx** — Serves DASH `.mpd` manifests and `.m4s` segments from `~/zync-media/dash/`. Uses `auth_request` directive to validate stream tokens before serving segments — the token check calls back to Streaming Service.

### Redis Key Namespaces

All services follow a strict key naming convention to prevent collisions:

| Prefix | Service | Examples |
|---|---|---|
| `auth:` | Auth | `auth:otp:{email}`, `auth:refresh:{userId}:{deviceId}`, `auth:blacklist:{jti}` |
| `rl:` | Gateway | `rl:user:{userId}`, `rl:ip:{ip}` |
| `stream:` | Streaming | `stream:token:{tokenId}`, `stream:active:{userId}` |
| `party:` | Watch Party | `party:{id}:state`, `party:{id}:members` |
| `chat:` | Chat | `chat:typing:{convId}`, `chat:presence:{userId}` |
| `notif:` | Notification | `notif:prefs:{userId}`, `notif:dedup:{userId}:{type}:{entityId}` |

---

## Database Architecture

### Supabase PostgreSQL (Cloud)

Each service owns a dedicated schema within a single Supabase instance — logical isolation without the overhead of separate database clusters.

| Service | Schema | Key Tables |
|---|---|---|
| Auth | `zync_auth` | `users_auth`, `refresh_tokens`, `devices` |
| User | `zync_user` | `users`, `contacts` |
| Chat | `zync_chat` | `conversations`, `conversation_members`, `messages`, `polls` |
| Movie | `zync_movie` | `movies`, `categories`, `movie_categories`, `cast_members`, `movie_ratings` |
| Streaming | `zync_streaming` | `stream_sessions`, `watch_progress` |
| Watch Party | `zync_party` | `watch_parties`, `party_members` |
| Notification | `zync_notification` | `notifications`, `notification_preferences` |

**Connection:** `jdbc:postgresql://db.YOUR_PROJECT_REF.supabase.co:5432/postgres?sslmode=require&currentSchema={schema}`

**DDL:** `spring.jpa.hibernate.ddl-auto=update` — Hibernate creates/updates tables automatically.

### DataStax Astra DB (Cassandra — Cloud)

Used exclusively by Chat Service for high-throughput time-series message storage.

| Keyspace | Table | Partition Key | Clustering |
|---|---|---|---|
| `zync_chat` | `chat_messages` | `conversation_id` | `created_at DESC` |

**Connection:** Secure connect bundle (`infra/astra/secure-connect-zync-db.zip`) + token-based auth.

### Why Dual Database for Chat?

- **Relational data** (conversations, members, permissions) needs JOINs and ACID → PostgreSQL
- **Message history** is append-only, time-ordered, read in reverse-chronological pages → Cassandra excels here
- At scale, a single Postgres table with billions of messages would degrade; Cassandra partitions by conversation for constant-time reads regardless of total message count

---

## Security

### Security Filters (ordered by execution)

| Filter | Order | What | Controlled By |
|---|---|---|---|
| `AdminIpWhitelistFilter` | -2 | Blocks `/admin/**` from non-whitelisted IPs | `security.admin-ip-whitelist-enabled` |
| `RequestSizeLimitFilter` | -1 | Rejects requests > configured max body size | `security.request-size-limit-enabled` |
| `SecurityHeadersFilter` | 0 | Adds security headers to every response | `security.headers-enabled` |
| `JwtAuthFilter` | 1 | Extracts + validates JWT, sets user context | `auth.jwt-validation` |
| `BruteForceProtectionFilter` | 2 | Redis-based login rate limiting per IP | `security.brute-force-protection-enabled` |

### Security Headers (added by `SecurityHeadersFilter`)

```
X-Content-Type-Options: nosniff
X-Frame-Options: DENY
Strict-Transport-Security: max-age=31536000; includeSubDomains
Content-Security-Policy: default-src 'self'
Permissions-Policy: camera=(), microphone=(), geolocation=()
Referrer-Policy: strict-origin-when-cross-origin
```

### Brute Force Protection

- Tracks failed login attempts per IP in Redis (`auth:bruteforce:{ip}`)
- After **5 failures** within 15 minutes → IP is locked out for **15 minutes**
- Lockout response: HTTP 429 with `Retry-After` header
- **Fail-open:** if Redis is unreachable, the filter skips (availability > security in dev)

### JWT Authentication

- Algorithm: HS256 (configurable)
- Access token TTL: 15 minutes
- Refresh token TTL: 7 days (stored in Redis, rotated on use)
- Token blacklisting: revoked JTIs stored in Redis with remaining TTL
- Public paths (no JWT required): `/auth/**`, `/actuator/**`

### How to Turn Security ON/OFF

All security features are controlled via feature flags in `application.properties`:

```properties
# === TURN OFF ALL SECURITY (development) ===
zync.features.auth.jwt-validation=false
zync.features.security.headers-enabled=false
zync.features.security.request-size-limit-enabled=false
zync.features.security.brute-force-protection-enabled=false
zync.features.security.admin-ip-whitelist-enabled=false
zync.features.security.audit-logging-enabled=false

# === TURN ON ALL SECURITY (production) ===
zync.features.auth.jwt-validation=true
zync.features.security.headers-enabled=true
zync.features.security.request-size-limit-enabled=true
zync.features.security.brute-force-protection-enabled=true
zync.features.security.admin-ip-whitelist-enabled=true
zync.features.security.admin-allowed-ips=10.0.0.1,10.0.0.2
zync.features.security.audit-logging-enabled=true
```

Or simply use the `dev` profile (`-Dspring.profiles.active=dev`) which disables all security by default.

---

## Feature Flags (Centralized Configuration)

All runtime behavior is controlled through a unified feature flag system. Flags are defined in `zync-common/config/FeatureFlags.java` and bound via `@ConfigurationProperties(prefix = "zync.features")`.

### Flag Categories

| Category | Prefix | Controls |
|---|---|---|
| Database | `zync.features.database.*` | Real DB vs H2, Cassandra on/off |
| Auth | `zync.features.auth.*` | JWT validation, OTP enforcement |
| Tracing | `zync.features.tracing.*` | HTTP/gRPC/Kafka/WebSocket trace propagation |
| Resilience | `zync.features.resilience.*` | Circuit breakers, retries, rate limiting |
| Kafka | `zync.features.kafka.*` | Event publishing on/off |
| Eureka | `zync.features.eureka.*` | Service discovery registration |
| Streaming | `zync.features.streaming.*` | Auto-transcode toggle |
| Security | `zync.features.security.*` | All security filters |

### Profile-Based Overrides

- **Default profile** (no `-Dspring.profiles.active`): Production mode — all features ON
- **`dev` profile** (`-Dspring.profiles.active=dev`): Development mode — JWT off, H2 database, no rate limiting, relaxed resilience

### Startup Logging

`FeatureFlagLogger` prints all active feature flag values on service startup:
```
[INFO] ═══ ZYNC Feature Flags ═══
[INFO]   database.use-real-db     = true
[INFO]   auth.jwt-validation      = true
[INFO]   tracing.enabled          = true
[INFO]   resilience.circuit-breaker = true
[INFO]   kafka.events-enabled     = true
[INFO]   security.headers-enabled = true
[INFO] ═══════════════════════════
```

---

## Observability Stack

### Distributed Tracing (OpenTelemetry → Jaeger)

Every service runs with the OpenTelemetry Java agent attached (`-javaagent:opentelemetry-javaagent.jar`). This provides **zero-code instrumentation** for:
- HTTP server requests (Spring MVC)
- HTTP client calls (RestTemplate, WebClient)
- gRPC client + server
- Kafka producer + consumer
- JDBC (PostgreSQL queries)
- Cassandra driver
- Hibernate ORM
- Spring scheduling

**Trace propagation across all boundaries:**
```
HTTP (W3C Traceparent header)
  → gRPC (metadata key "traceparent")
    → Kafka (record header "traceparent")
      → WebSocket (STOMP header "traceparent")
```

**Access:** http://localhost:16686 (Jaeger UI)

### Metrics (Prometheus + Grafana)

Prometheus scrapes `/actuator/prometheus` from all services every 15s.

**Custom metrics beyond Spring Boot defaults:**

| Metric | Type | Service |
|---|---|---|
| `grpc.client.duration` | Timer | Auth, Chat, Streaming, WatchParty |
| `chat.websocket.active_connections` | Gauge | Chat |
| `party.active.sessions` | Gauge | Watch Party |
| `party.active.parties` | Gauge | Watch Party |
| `notification.events.processed` | Counter | Notification |
| `streaming.tokens.issued` | Counter | Streaming |
| `resilience4j.circuitbreaker.*` | Various | All gRPC clients |

**Grafana Dashboards (8 total, auto-provisioned):**
- ZYNC System Overview — all services health, cross-service rates
- Per-service dashboards (Auth, User, Chat, Movie, Streaming, WatchParty, Notification)

**Access:** http://localhost:3000 (admin/admin)

### Logging

All services use **Logback** with structured JSON output in production and human-readable console format in dev.

**Log file location:** `logs/{servicename}.log`

**MDC context (injected by TracingFilter):**
```
traceId={128-bit-hex}  spanId={64-bit-hex}  service={service-name}  userId={authenticated-user}
```

**Log configuration:** Each service has `src/main/resources/logback-spring.xml` with:
- Console appender (dev) — colored, single-line
- File appender (prod) — rolling, 30-day retention, gzip compression
- JSON appender (optional) — for log aggregation systems

**Controlling log verbosity:**
```properties
# Quiet mode
logging.level.root=WARN
logging.level.com.zync=INFO
zync.features.tracing.log-requests=false

# Debug mode
logging.level.root=DEBUG
logging.level.com.zync=DEBUG
zync.features.tracing.log-requests=true
```

---

## Getting Started

### Prerequisites

| Tool | Version | Install |
|---|---|---|
| Java JDK | 25+ | `sdk install java 25-open` |
| Maven | 3.9+ | `brew install maven` |
| Colima | Latest | `brew install colima` |
| Docker CLI | Latest | `brew install docker` |
| Docker Compose | v2+ | `brew install docker-compose` |
| k6 (optional) | Latest | `brew install k6` |

### 1. Start Colima

```bash
colima start --cpu 4 --memory 6
```

### 2. Start Infrastructure Containers

```bash
docker compose -f docker-compose.dev.yml up -d
```

Wait for all containers to be healthy:
```bash
docker compose -f docker-compose.dev.yml ps
```

### 3. Build All Modules

```bash
mvn clean install -DskipTests
```

### 4. Start the Full Stack

```bash
./start-dev.sh
```

This script:
1. Downloads the OpenTelemetry Java agent (if not present)
2. Starts Eureka first, waits for readiness
3. Starts Gateway
4. Starts all 7 services with OTEL agent attached
5. Waits for health checks on all services
6. Prints access URLs

### 5. Verify

| Service | Health Check |
|---|---|
| Eureka | http://localhost:8761 |
| Gateway | http://localhost:8080/actuator/health |
| Auth | http://localhost:8081/actuator/health |
| User | http://localhost:8082/actuator/health |
| Movie | http://localhost:8083/actuator/health |
| Streaming | http://localhost:8084/actuator/health |
| Watch Party | http://localhost:8085/actuator/health |
| Chat | http://localhost:8086/actuator/health |
| Notification | http://localhost:8087/actuator/health |

### 6. Run E2E Tests

```bash
# One-time: seed test fixtures in Supabase SQL Editor
# File: infra/supabase/e2e-fixtures.sql

mvn -pl zync-e2e-tests verify
```

### 7. Run Load Tests

```bash
bash infra/k6/run-all.sh
```

---

## API Reference

### Auth Service

| Method | Path | Description |
|---|---|---|
| POST | `/auth/register` | Register new user |
| POST | `/auth/login` | Login (returns JWT) |
| POST | `/auth/refresh` | Refresh access token |
| POST | `/auth/logout` | Revoke refresh token |
| POST | `/auth/verify-otp` | Verify email OTP |

### User Service

| Method | Path | Description |
|---|---|---|
| GET | `/users/me` | Get current user profile |
| PUT | `/users/me` | Update profile |
| GET | `/users/search?q=` | Search users |
| POST | `/users/contacts/request` | Send friend request |
| PUT | `/users/contacts/{id}/accept` | Accept friend request |
| GET | `/users/contacts` | List contacts |

### Chat Service

| Method | Path | Description |
|---|---|---|
| POST | `/conversations` | Create conversation (DM/group/channel) |
| GET | `/conversations` | List user's conversations |
| POST | `/conversations/{id}/messages` | Send message |
| GET | `/conversations/{id}/messages` | Get message history |
| WS | `/ws` | WebSocket (STOMP) endpoint |

### Movie Service

| Method | Path | Description |
|---|---|---|
| POST | `/graphql` | GraphQL endpoint (queries + mutations) |
| POST | `/admin/movies` | Create movie (admin) |
| PUT | `/admin/movies/{id}` | Update movie (admin) |
| DELETE | `/admin/movies/{id}` | Delete movie (admin) |

### Streaming Service

| Method | Path | Description |
|---|---|---|
| POST | `/stream/{movieId}/token` | Issue stream token |
| PUT | `/stream/{movieId}/progress` | Update watch progress |
| GET | `/stream/{movieId}/progress` | Get watch progress |
| POST | `/admin/stream/{movieId}/transcode` | Trigger transcoding (admin) |

### Watch Party Service

| Method | Path | Description |
|---|---|---|
| POST | `/party` | Create watch party |
| POST | `/party/{id}/join` | Join party |
| POST | `/party/{id}/leave` | Leave party |
| POST | `/party/{id}/end` | End party (host only) |
| WS | `/ws` | WebSocket for sync commands |

### Notification Service

| Method | Path | Description |
|---|---|---|
| GET | `/notifications` | Get user notifications |
| GET | `/notifications/unread/count` | Unread count |
| PUT | `/notifications/read-all` | Mark all read |
| PUT | `/notifications/{id}/read` | Mark one read |

---

## Load Test Results (Dev Environment)

| Scenario | Requests | Errors | p95 Latency | Notes |
|---|---|---|---|---|
| Stream Token Issuance | 690 | 0 | 355 ms | Redis + gRPC + Supabase |
| Chat Throughput | 348 | 0 | 650 ms | Postgres + Cassandra dual-write + Kafka |
| Party Join (15 concurrent) | 32 | 0 | 3.4 s | Redis serialization bottleneck (known) |

*Note: Latency is dominated by cloud DB round-trips (~100ms each). Production-region databases would reduce these by ~10×.*

---

## Contributing

1. Follow the execution plan (`zync_backend_execution_plan.md`)
2. One sub-phase at a time — update `update.md` after each
3. Use DTOs for all API boundaries — never expose JPA entities
4. All new gRPC clients must have circuit breaker + retry + time limiter
5. All Kafka publishers must be `@Async` fire-and-forget
6. Feature toggles for any new behavior — never hardcode
7. Run `mvn clean install -DskipTests` to verify compilation before committing

---

## License

Proprietary — All rights reserved.

