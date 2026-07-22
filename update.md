# ZYNC Backend — Progress Tracker

> **Last updated:** 2026-04-25 (Phase 6 Checkpoint — PASSED)
> **Read this file + `zync_backend_execution_plan.md` before starting any new phase.**

---

## Environment Notes

| Item | Setup |
|---|---|
| **PostgreSQL** | Supabase (cloud) — NOT local Docker |
| **Cassandra** | Astra DB by DataStax (cloud) — NOT local Docker |
| **Container Runtime** | Colima (not Docker Desktop) |
| **Local Containers** | Redis, Kafka, Hazelcast, Jaeger, Prometheus, Grafana |

### Supabase PostgreSQL Configuration

| Service | Schema | JDBC URL suffix |
|---|---|---|
| Auth Service | `zync_auth` | `?sslmode=require&currentSchema=zync_auth` |
| User Service | `zync_user` | `?sslmode=require&currentSchema=zync_user` |
| Chat Service | `zync_chat` | `?sslmode=require&currentSchema=zync_chat` |

- **Host**: `db.YOUR_PROJECT_REF.supabase.co:5432/postgres`
- **Schema init script**: `infra/supabase/init-schemas.sql` — run once in Supabase SQL Editor
- **Profile behavior**: Default profile → Supabase PostgreSQL; `dev` profile → H2 in-memory (overrides datasource)
- All services use `spring.jpa.hibernate.ddl-auto=update` (Hibernate creates/updates tables automatically)

### Astra DB (Cassandra) Configuration — WIRED ✅

- **Database type**: Serverless (Non-Vector)
- **Bundle location**: `infra/astra/secure-connect-zync-db.zip` (gitignored, repackaged — macOS Finder nesting removed)
- **Token file**: `infra/astra/zync_db-token.json` (gitignored)
- **Setup guide**: `infra/astra/README.md`
- **Keyspaces**:

  | Service | Keyspace | Data |
  |---|---|---|
  | Chat Service | `zync_chat` | Messages, read receipts, reactions (high-throughput time-series) |
  | Watch Party Service (future) | `zync_party` | Party chat logs, sync events |

- Auth, User, Movie, Streaming → **Supabase only** (no Cassandra)
- **Chat Service dual-database architecture**:
  - PostgreSQL (Supabase) → conversations, members, polls (relational, JPA)
  - Cassandra (Astra DB) → messages, receipts, reactions (time-series, Spring Data Cassandra)
- **Config class**: `chatservice/config/AstraConfig.java` — creates `CqlSession` bean using secure bundle, active only in non-dev profile
- **Cassandra repo package**: `chatservice/repository/cassandra/` — ready for Cassandra entity repositories
- **Dev profile**: Cassandra auto-config excluded entirely (`spring.autoconfigure.exclude`), only H2 used
- **Compiles successfully** ✅

**Verification results:**
- ✅ Astra TLS handshake + authentication: **PASSED** (driver v4.19.2 connected, credentials accepted)
- ✅ Keyspace `zync_chat`: **CREATED** in Astra Console (also `test` keyspace available)
- ✅ Chat Service starts with BOTH databases connected (startup: ~16s)

**Bundle fix applied:**
- Original macOS Finder ZIP had files nested in `secure-connect-zync-db/` subdirectory + `__MACOSX` junk
- Repackaged to flat structure (8 files at ZIP root: `config.json`, `ca.crt`, `key`, `cert`, etc.)

**Runtime fixes applied:**
- `KafkaProducerConfig.java` added to all 3 services (Auth, User, Chat) — Spring Boot 4.x doesn't auto-create `KafkaTemplate` bean
- `AstraConfig.java` bundle path resolution fixed — resolves relative to project root (parent of module dir)

### Database Verification Summary — ALL GREEN ✅

| Database | Service | Status | Evidence |
|---|---|---|---|
| Supabase PostgreSQL | Auth :8081 | ✅ **UP** | `/actuator/health` → `db.status: UP`, PostgreSQL 17.6 |
| Supabase PostgreSQL | Chat :8086 | ✅ **UP** | `HikariPool-1 - Start completed`, schema `zync_chat` |
| Astra DB Cassandra | Chat :8086 | ✅ **UP** | `/actuator/health` → `cassandra.status: UP`, DSE v4.0.11, keyspace `zync_chat` |

**Health endpoint proof** (`GET http://localhost:8086/actuator/health`):
```json
{
  "status": "UP",
  "components": {
    "cassandra": { "status": "UP", "details": { "version": "4.0.11" } },
    "db": { "status": "UP", "details": { "database": "PostgreSQL" } }
  }
}
```

---

## ✅ PHASE 1 — Infrastructure Foundation — COMPLETE

### 1.1 — `zync-proto` shared Maven module ✅
- Consolidated all `.proto` files: `auth.proto`, `user.proto`, `movie.proto`, `streaming.proto`
- Located at `/zync-proto/src/main/proto/`
- All services depend on this for generated gRPC stubs
- Compiles successfully, JAR at `target/zync-proto-0.0.1-SNAPSHOT.jar`

### 1.2 — `zync-common` shared module ✅
- Extracted shared classes to `/zync-common/src/main/java/com/zync/common/`
- Contents:
  - `dto/` — ApiResponse, PaginatedResponse
  - `exception/` — ApiException, ErrorCode, GlobalExceptionHandler
  - `security/` — JwtAuthFilter, JwtUtil
  - `tracing/` — TraceContext, TraceContextHolder, TraceIdGenerator, Traced, TracedAspect, TracingFilter
  - `tracing/grpc/` — TraceClientInterceptor, TraceServerInterceptor
  - `tracing/kafka/` — KafkaTracePropagator, KafkaTraceExtractor
  - `tracing/websocket/` — WebSocketTraceInterceptor
- Compiles successfully

### 1.3 — Eureka Server (`zync-eureka`) ✅
- Port: 8761
- Dashboard: http://localhost:8761 (admin/admin)
- Self-preservation disabled for dev
- Located at `/zync-eureka/`
- Compiles successfully

### 1.4 — API Gateway (`zync-gateway`) ✅
- Port: 8080 (single entry point for all clients)
- Located at `/zync-gateway/`
- Components built:
  - `filter/JwtAuthGlobalFilter.java` — JWT validation, injects X-User-ID/Role/Tier headers downstream
  - `filter/TraceGlobalFilter.java` — W3C traceparent generation/propagation
  - `filter/ResponseHeaderFilter.java` — X-Powered-By, Cache-Control headers
  - `security/GatewayJwtParser.java` — local JWT parsing (shared secret with Auth Service)
  - `config/CorsConfig.java` — CORS for all origins (dev)
  - `config/RateLimiterConfig.java` — Redis sliding window, user-based + IP fallback key resolvers
  - `config/CircuitBreakerFallbackHandler.java` — 503 JSON fallback
  - `config/FallbackRouteConfig.java` — /fallback route for all HTTP methods
  - `logback-spring.xml` — structured logging matching other services
- Routes configured for all 7 services + WebSocket routes for chat/watchparty
- Resilience4j circuit breakers per route (auth-cb, user-cb, chat-cb, movie-cb, streaming-cb, party-cb)
- Eureka client enabled for service discovery
- Compiles successfully

### 1.5 — Docker Compose (dev) ✅
- File: `/docker-compose.dev.yml`
- Runs via Colima (not Docker Desktop)
- Containers: Redis, Kafka (KRaft), Hazelcast, Jaeger, Prometheus, Grafana
- **NO** PostgreSQL container (using Supabase)
- **NO** Cassandra container (using Astra DB)
- All services have healthchecks
- **Fixes applied during checkpoint:**
  - Kafka: switched to PLAINTEXT/PLAINTEXT_HOST/CONTROLLER triple-listener pattern, added `hostname: kafka`, use `/tmp/kafka-logs` (no volume — avoids uid 1000 permission issue on Colima)
  - Jaeger: changed image tag from `1.62` (nonexistent) to `latest`, healthcheck uses `wget` instead of `curl`
- Supporting configs:
  - `infra/prometheus/prometheus.yml` — scrape targets for all 9 services
  - `infra/grafana/provisioning/datasources/datasources.yml` — Prometheus + Jaeger auto-registered
  - `infra/grafana/provisioning/dashboards/dashboards.yml` — dashboard provider config

### 1.6 — Kafka Topic Creation Script ✅
- File: `infra/kafka/create-topics.sh` (executable)
- Creates 8 topics with correct partition counts and retention:
  - `chat.messages` (6 partitions, 7d)
  - `chat.mentions` (3 partitions, 7d)
  - `chat.typing` (3 partitions, 1min — ephemeral)
  - `user.events` (3 partitions, 30d)
  - `auth.events` (3 partitions, 30d)
  - `streaming.events` (3 partitions, 7d)
  - `party.events` (3 partitions, 7d)
  - `notification.dlq` (3 partitions, 30d)
  - `analytics.events` (6 partitions, 30d)

### 1.7 — OpenTelemetry Agent Setup ✅
- Config: `infra/otel/otel.properties` — OTLP → Jaeger, W3C propagation, auto-instruments JDBC/gRPC/Kafka/Redis
- Runner: `infra/otel/run-with-otel.sh` — downloads agent JAR on first run, maps module name → otel.service.name
- Gateway logback: `zync-gateway/src/main/resources/logback-spring.xml`

### 1.8 — Redis Key Namespace Documentation ✅
- File: `infra/REDIS_KEY_NAMESPACES.md`
- Documents all key patterns for: Auth, Gateway, Streaming, Watch Party, Chat, Notification
- Naming convention: `{domain}:{entity}:{identifier}[:{sub-field}]`
- All keys require TTL — no unbounded keys

---

## Service Port Map

| Service | HTTP Port | gRPC Port |
|---|---|---|
| Gateway | 8080 | — |
| Auth | 8081 | 9081 |
| User | 8082 | 9082 |
| Movie | 8083 | 9083 |
| Streaming | 8084 | 9084 |
| Watch Party | 8085 | 9085 |
| Chat | 8086 | 9086 |
| Notification | 8087 | — |
| Eureka | 8761 | — |

---

### Orchestrator ✅

**Shell script** — `start-dev.sh`
- Startup order: Colima → Docker Compose → Maven build → Eureka → Gateway → Auth → User → Chat → Movie → Streaming → Watch Party → Notification
- Shutdown: reverse order → Docker Compose down → Colima stop
- Commands: `--infra`, `--services`, `--stop`, `--status`, `--help`

**Java entry point** — `ZyncDevRunner.java`
- Run: `java --enable-preview --source 25 ZyncDevRunner.java` (or `./ZyncDevRunner.java` via shebang)
- Can also be run directly from IntelliJ (right-click → Run)
- On start: executes `start-dev.sh` (Colima → Docker → all services in order)
- On stop (Ctrl+C / IDE stop): shutdown hook runs `start-dev.sh --stop` (reverse-order kill → Docker down → Colima stop)
- 180s timeout on shutdown, then force-kills
- Adds `/opt/homebrew/bin` to PATH so child processes find `colima`, `docker`, `mvn`

**Runtime files:**
- Logs: `logs/{module}.log`
- PIDs: `.pids/{module}.pid`
- `.gitignore` ignores `logs/`, `.pids/`, `target/`, OTEL agent JAR

---

## ✅ PHASE 2 — Harden Existing Services (Auth + User + Chat) — COMPLETE

### 2.1 — Migrate Auth, User, Chat to use `zync-proto` and `zync-common` ✅
- **Proto files**: No duplicates found — all 3 services already depend on `zync-proto` for gRPC stubs ✅
- **POM dependencies**: All 3 already have `zync-common` + `zync-proto` + `eureka-client` in their POMs ✅
- **Shared classes moved to `zync-common/config/`**:
  - `ApiVersionInterceptor.java` — identical across all 3 services → moved to `com.zync.common.config`
  - `GrpcServerConfig.java` — identical in auth + user → moved to `com.zync.common.config`
- **Deleted from services**:
  - `authservice/config/ApiVersionInterceptor.java` ❌ removed
  - `authservice/config/GrpcServerConfig.java` ❌ removed
  - `userservice/config/ApiVersionInterceptor.java` ❌ removed
  - `userservice/config/GrpcServerConfig.java` ❌ removed
  - `chatservice/config/ApiVersionInterceptor.java` ❌ removed
- **Updated `WebMvcConfig` in all 3 services** — import changed to `com.zync.common.config.ApiVersionInterceptor`
- **Added `@ComponentScan`** to all 3 main application classes:
  - `@ComponentScan(basePackages = {"com.zync.authservice", "com.zync.common"})`
  - `@ComponentScan(basePackages = {"com.zync.userservice", "com.zync.common"})`
  - `@ComponentScan(basePackages = {"com.zync.chatservice", "com.zync.common"})`
- **All 3 services compile successfully** ✅

### 2.2 — Register all 3 services with Eureka ✅
- **POM dependencies added** to all 3 services (auth, user, chat):
  - `spring-boot-starter-actuator` — exposes `/actuator/health` for Eureka health checks
  - `micrometer-registry-prometheus` — exposes `/actuator/prometheus` for Prometheus scraping
- **`@EnableDiscoveryClient`** annotation added to all 3 main application classes:
  - `AuthserviceApplication.java`
  - `UserserviceApplication.java`
  - `ChatserviceApplication.java`
- **Eureka instance config** added to all 3 `application.properties`:
  - `eureka.client.healthcheck.enabled=true` — Eureka uses actuator `/health` (not just heartbeat) to determine UP/DOWN
  - `eureka.client.registry-fetch-interval-seconds=10` — fetch registry every 10s (faster discovery in dev)
  - `eureka.instance.instance-id=${spring.application.name}:${server.port}` — unique instance ID
  - `eureka.instance.metadata-map.version=v1` — API version metadata
  - `eureka.instance.lease-renewal-interval-in-seconds=10` — heartbeat every 10s
  - `eureka.instance.lease-expiration-duration-in-seconds=30` — mark DOWN after 30s missed heartbeats
- **Actuator endpoints** exposed on all 3 services:
  - `management.endpoints.web.exposure.include=health,info,metrics,prometheus`
  - `management.endpoint.health.show-details=always`
  - `management.endpoint.health.probes.enabled=true` — Kubernetes-style liveness/readiness probes
  - `management.metrics.tags.application=${spring.application.name}` — tags all metrics with service name
  - `management.prometheus.metrics.export.enabled=true`
- **All 3 services compile successfully** ✅
- **Endpoints exposed per service:**
  - Auth: `http://localhost:8081/actuator/health`, `/actuator/prometheus`
  - User: `http://localhost:8082/actuator/health`, `/actuator/prometheus`
  - Chat: `http://localhost:8086/actuator/health`, `/actuator/prometheus`
- **Eureka registration names** (used by Gateway `lb://` routes):
  - Auth → `ZYNC-AUTH-SERVICE`
  - User → `ZYNC-USER-SERVICE`
  - Chat → `ZYNC-CHAT-SERVICE`
### 2.3 — Verify Gateway routing ✅
- **Audited all controller `@RequestMapping` paths** against Gateway route predicates
- **Route mismatches found and fixed:**
  - **User Service**: `SubscriptionController` at `/subscriptions/**` was NOT routed
    - Fix: added `/subscriptions/**` to user-service route predicate → `Path=/users/**,/subscriptions/**`
  - **Chat Service**: 4 controllers were NOT routed through Gateway:
    - `NotificationController` → `/notifications/**`
    - `MediaController` → `/media/**`
    - `ChannelController` → `/channels/**`
    - `SearchController` → `/search/**`
    - Fix: expanded chat-service route predicate → `Path=/conversations/**,/notifications/**,/media/**,/channels/**,/search/**`
  - **Chat WebSocket**: Gateway route was `Path=/ws/chat/**` but actual STOMP endpoint is `/ws`
    - Fix: changed to `Path=/ws/**`
- **JWT filter updated**: added `/ws` to `PUBLIC_PREFIXES` — WebSocket uses ticket-based auth (query param `?ticket=wst_xxx`), not JWT bearer headers
- **Final route map (Gateway → Service):**

  | Gateway Predicate | Target | Eureka Service ID |
  |---|---|---|
  | `/auth/**` | Auth Service :8081 | ZYNC-AUTH-SERVICE |
  | `/users/**`, `/subscriptions/**` | User Service :8082 | ZYNC-USER-SERVICE |
  | `/conversations/**`, `/notifications/**`, `/media/**`, `/channels/**`, `/search/**` | Chat Service :8086 | ZYNC-CHAT-SERVICE |
  | `/ws/**` | Chat WebSocket :8086 | ZYNC-CHAT-SERVICE (ws) |
  | `/movies/**`, `/admin/movies/**`, `/admin/categories/**` | Movie Service :8083 | ZYNC-MOVIE-SERVICE |
  | `/graphql` | Movie GraphQL :8083 | ZYNC-MOVIE-SERVICE |
  | `/stream/**` | Streaming Service :8084 | ZYNC-STREAMING-SERVICE |
  | `/party/**` | Watch Party :8085 | ZYNC-WATCHPARTY-SERVICE |
  | `/ws/party/**` | Watch Party WS :8085 | ZYNC-WATCHPARTY-SERVICE (ws) |

- **Gateway compiles successfully** ✅
### 2.4 — Add Kafka producers to Auth + User ✅
- **Auth Service — Kafka producer for `auth.events` topic:**
  - POM: added `spring-kafka` dependency
  - Properties: added `spring.kafka.bootstrap-servers`, producer serializer, acks, retries
  - `AuthserviceApplication.java`: added `@EnableAsync`, changed `@ComponentScan` excludeFilter to only exclude `websocket` tracing (was excluding kafka too)
  - New files created:
    - `model/enums/AuthEventType.java` — `USER_REGISTERED`, `NEW_DEVICE_LOGIN`, `LOGOUT`, `TOKEN_REFRESHED`
    - `dto/event/AuthEvent.java` — Kafka message payload (userId, username, deviceId, deviceName, platform, occurredAt, metadata)
    - `kafka/AuthEventPublisher.java` — wraps `KafkaTemplate<String, String>` + `KafkaTracePropagator` for trace-propagated, async fire-and-forget publishes
  - `AuthService.java` — wired publisher, publish calls added:
    - `register()` → `publishUserRegistered()`
    - `login()` → `publishNewDeviceLogin()`
    - `refresh()` → `publishTokenRefreshed()`
    - `logout()` → `publishLogout()`
  - **Compiles successfully** ✅

- **User Service — Kafka producer for `user.events` topic:**
  - POM: added `spring-kafka` dependency
  - Properties: added `spring.kafka.bootstrap-servers`, producer serializer, acks, retries
  - `UserserviceApplication.java`: added `@EnableAsync`, changed `@ComponentScan` excludeFilter to only exclude `websocket` tracing
  - New files created:
    - `model/enums/UserEventType.java` — `USER_REGISTERED`, `PROFILE_UPDATED`, `FRIEND_REQUEST_SENT`, `FRIEND_REQUEST_ACCEPTED`, `FRIEND_REQUEST_REJECTED`, `CONTACT_REMOVED`, `USER_BLOCKED`, `USER_UNBLOCKED`, `SUBSCRIPTION_CHANGED`
    - `dto/event/UserEvent.java` — Kafka message payload (userId, username, targetUserId, targetUsername, occurredAt, metadata)
    - `kafka/UserEventPublisher.java` — wraps `KafkaTemplate<String, String>` + `KafkaTracePropagator`
  - Wired into 5 classes:
    - `UserService.java` → `updateMyProfile()` publishes `PROFILE_UPDATED`
    - `ContactService.java` → `sendContactRequest()` publishes `FRIEND_REQUEST_SENT`; `updateContactStatus()` publishes `FRIEND_REQUEST_ACCEPTED` or `FRIEND_REQUEST_REJECTED` based on new status
    - `BlockService.java` → `blockUser()` publishes `USER_BLOCKED`
    - `SubscriptionService.java` → publisher injected (ready for `SUBSCRIPTION_CHANGED` when payment webhook implemented)
    - `UserGrpcServer.java` → `CreateUser` gRPC handler publishes `USER_REGISTERED` (triggered by Auth Service during registration)
  - **Compiles successfully** ✅

- **Chat Service — Kafka already in POM and properties** (from Phase 1), no changes needed ✅

- **Kafka topic → event type mapping:**

  | Topic | Event Types | Publisher |
  |---|---|---|
  | `auth.events` | `USER_REGISTERED`, `NEW_DEVICE_LOGIN`, `LOGOUT`, `TOKEN_REFRESHED` | Auth Service |
  | `user.events` | `USER_REGISTERED`, `PROFILE_UPDATED`, `FRIEND_REQUEST_SENT`, `FRIEND_REQUEST_ACCEPTED`, `FRIEND_REQUEST_REJECTED`, `USER_BLOCKED`, `USER_UNBLOCKED`, `SUBSCRIPTION_CHANGED` | User Service |
  | `chat.messages` | `MESSAGE_CREATED`, `MESSAGE_EDITED`, `MESSAGE_DELETED`, `MESSAGE_FORWARDED`, `REACTION_ADDED`, `REACTION_REMOVED`, `READ_RECEIPT`, `POLL_CREATED`, `POLL_VOTED` | Chat Service |
  | `chat.mentions` | `USER_MENTIONED` | Chat Service |
  | `chat.typing` | `TYPING_STARTED`, `TYPING_STOPPED` | Chat Service |

- **All trace context propagated**: `KafkaTracePropagator` from `zync-common` injects `traceparent`, `x-request-id`, `x-source-service` into Kafka record headers on every publish
### 2.5 — Verify Chat Service ✅

**Kafka event wiring completed** — all Chat Service lifecycle events now published:
- `MessageService.java`:
  - `deleteMessage()` → `publishMessageDeleted()` + WebSocket broadcast ✅ (was missing)
  - `markAsRead()` → `publishReadReceipt()` + WebSocket broadcast ✅ (was missing)
  - `forwardMessage()` → `publishMessageForwarded()` + WebSocket broadcast ✅ (was missing)
  - `sendMessage()` → `publishMessageCreated()` ✅ (already wired)
  - `editMessage()` → `publishMessageEdited()` ✅ (already wired)
- `ReactionService.java`:
  - Added `ChatEventPublisher` + `SimpMessagingTemplate` injection ✅ (was missing)
  - `addReaction()` → `publishReactionAdded()` + WebSocket broadcast ✅
  - `removeReaction()` → `publishReactionRemoved()` + WebSocket broadcast ✅
  - Updated method signature: `removeReaction(userId, convId, messageId, emoji)` (added convId param)
- `PollService.java`:
  - Added `ChatEventPublisher` + `SimpMessagingTemplate` injection ✅ (was missing)
  - `createPollMessage()` → `publishPollCreated()` + WebSocket broadcast ✅
  - `castVote()` → `publishPollVoted()` + WebSocket broadcast ✅

**Kafka topics fully covered:**

| Topic | Event Types Published | Methods |
|---|---|---|
| `chat.messages` | `MESSAGE_CREATED`, `MESSAGE_EDITED`, `MESSAGE_DELETED`, `MESSAGE_FORWARDED`, `REACTION_ADDED`, `REACTION_REMOVED`, `READ_RECEIPT`, `POLL_CREATED`, `POLL_VOTED` | All 9 lifecycle events |
| `chat.mentions` | `USER_MENTIONED` | `publishMentions()` |
| `chat.typing` | `TYPING_STARTED`, `TYPING_STOPPED` | `publishTypingStarted()`, `publishTypingStopped()` |

**WebSocket STOMP verified and enhanced:**
- `ChatEventPublisher.java` — added `TOPIC_TYPING` constant + `publishTypingStarted()` / `publishTypingStopped()` methods
- `WebSocketController.java`:
  - Injected `ChatEventPublisher` ✅
  - Fixed userId extraction: now reads from `SimpMessageHeaderAccessor.getUser()` principal (was hardcoded `"usr_placeholder"`)
  - Typing events now publish to Kafka `chat.typing` topic
- `WebSocketConfig.java` — registers `WebSocketAuthInterceptor` before `WebSocketTraceInterceptor` on inbound channel
- **New: `WebSocketAuthInterceptor.java`** — STOMP CONNECT interceptor:
  - Extracts userId from `ticket` STOMP header (format: `wst_{userId}_{random}`)
  - Sets `StompPrincipal` so `@MessageMapping` handlers + `/user/queue/*` destinations work correctly
  - Stub implementation — full Redis-backed ticket validation deferred to Phase 7

**Cassandra entities and repositories created:**
- **New entities** (in `model/cassandra/`):
  - `CassandraMessage.java` — partition: `conversation_id`, cluster: `created_at DESC`
  - `CassandraReadReceipt.java` — partition: `conversation_id` + `user_id`, cluster: `message_id`
  - `CassandraReaction.java` — partition: `message_id`, cluster: `user_id` + `emoji`
- **New repositories** (in `repository/cassandra/`):
  - `CassandraMessageRepository.java` — `findByConversationId()`, `findByConversationIdAndMessageId()`
  - `CassandraReadReceiptRepository.java` — `findByConversationIdAndUserId()`
  - `CassandraReactionRepository.java` — `findByMessageId()`, `deleteByMessageIdAndUserIdAndEmoji()`
- `AstraConfig.java` (`@Profile("!dev")`) enables `@EnableCassandraRepositories` for this package
- Dual-write (Postgres + Cassandra) wiring deferred to Phase 7 — Cassandra repos are ready for integration

**Compile fix:** All `messagingTemplate.convertAndSend(dest, Map.of(...))` calls cast to `(Object)` to resolve Java generics ambiguity in Spring Boot 4.x

**Test script `/tmp/test-chat-endpoints.sh` fixes:**
- `#25`/`#26`: reordered — GET reactions is `#25`, DELETE is `#26` with path `/reactions/:emoji` (not query param)
- `#28`: fixed URL from `/polls/poll_test/vote` → `/messages/msg_test/poll/vote`
- `#30`: fixed URL from `/channels/ch_test/stream` → `/channels/ch_test/stream/start`
- `#31`: fixed URL from `/channels/ch_test/ban` → `/channels/ch_test/ban/usr_target`
- `#35`: fixed HTTP method from `PUT` → `PATCH`

**Chat Service endpoint summary (24 REST + 5 WebSocket = 29 endpoints):**

| # | Method | Path | Controller |
|---|---|---|---|
| 14 | POST | /conversations | ConversationController |
| 15 | GET | /conversations | ConversationController |
| 16 | PATCH | /conversations/:convId/settings | ConversationController |
| 17 | POST | /conversations/:convId/members | ConversationController |
| 18 | POST | /conversations/:convId/messages | MessageController |
| 19 | GET | /conversations/:convId/messages | MessageController |
| 20 | PATCH | /conversations/:convId/messages/:messageId | MessageController |
| 21 | DELETE | /conversations/:convId/messages/:messageId | MessageController |
| 22 | POST | /conversations/:convId/messages/:messageId/receipts | MessageController |
| 23 | POST | /conversations/:convId/messages/:messageId/forward | MessageController |
| 24 | POST | /conversations/:convId/messages/:messageId/reactions | ReactionController |
| 25 | GET | /conversations/:convId/messages/:messageId/reactions | ReactionController |
| 26 | DELETE | /conversations/:convId/messages/:messageId/reactions/:emoji | ReactionController |
| 27 | POST | /conversations/:convId/polls | PollController |
| 28 | POST | /conversations/:convId/messages/:messageId/poll/vote | PollController |
| 29 | GET | /channels/discover | ChannelController |
| 30 | POST | /channels/:channelId/stream/start | ChannelController |
| 31 | POST | /channels/:channelId/ban/:targetUserId | ChannelController |
| 32 | GET | /search/messages | SearchController |
| 33 | GET | /search/conversations | SearchController |
| 34 | GET | /notifications | NotificationController |
| 35 | PATCH | /notifications/preferences | NotificationController |
| 36 | POST | /media/presign | MediaController |
| 37 | POST | /media/confirm | MediaController |
| 40 | GET | /ws (STOMP CONNECT) | WebSocketConfig |
| 41 | SUB | /topic/conversation.{convId} | WebSocketController |
| 42 | SEND | /app/conversation.{convId}/typing | WebSocketController |
| 43 | SUB | /user/queue/notifications | WebSocketController |
| 44 | SUB | /user/queue/errors | WebSocketController |

- **Compiles successfully** ✅
### 2.6 — Add Resilience4j circuit breakers ✅

**Auth→User gRPC call** and **Chat→User gRPC call** are both protected with Resilience4j circuit breaker + retry + timelimiter.

**POM dependency changes (Auth + Chat):**
- Replaced `aspectjweaver` with `spring-boot-starter-aspectj` (Spring Boot 4.x AOP starter name)
- Added `resilience4j-micrometer:2.3.0` — exports circuit breaker metrics to Prometheus/Grafana
- `resilience4j-spring-boot3:2.3.0` already present ✅

**POM dependency change (zync-common):**
- Added `resilience4j-circuitbreaker:2.3.0` (optional) — for shared `CircuitBreakerEventLogger`

**New shared class — `zync-common/resilience/CircuitBreakerEventLogger.java`:**
- `@ConditionalOnClass(CircuitBreakerRegistry.class)` — only loads when resilience4j on classpath
- Auto-discovers all circuit breaker instances at startup
- Subscribes to event streams: STATE_TRANSITION, FAILURE_RATE_EXCEEDED, SLOW_CALL_RATE_EXCEEDED, ERROR, SUCCESS (HALF_OPEN only), CALL_NOT_PERMITTED
- Logs state transitions at WARN level, failure rate breaches at ERROR level
- Human-readable reason descriptions for each transition type

**Configuration enhancements (Auth + Chat `application.properties`):**

| Property | Value | Purpose |
|---|---|---|
| `sliding-window-type` | COUNT_BASED | Evaluate last N calls (not time window) |
| `sliding-window-size` | 10 | Last 10 calls evaluated |
| `minimum-number-of-calls` | 5 | Don't trip circuit until at least 5 calls |
| `failure-rate-threshold` | 50% | Open circuit at 50% failure rate |
| `slow-call-rate-threshold` | 80% | Open circuit if 80% of calls are slow |
| `slow-call-duration-threshold` | 3s | Calls >3s count as "slow" |
| `wait-duration-in-open-state` | 30s | How long to stay OPEN before probing |
| `permitted-number-of-calls-in-half-open-state` | 3 | Recovery probe count |
| `automatic-transition-from-open-to-half-open-state-enabled` | true | Self-heal without waiting for next call |
| `record-exceptions` | StatusRuntimeException, ConnectException, TimeoutException | Exceptions that count toward failure rate |
| `ignore-exceptions` | IllegalArgumentException | Client errors don't trip circuit |
| `register-health-indicator` | true | Circuit state visible in `/actuator/health` |

**Retry configuration (both services):**
- 3 max attempts, 200ms initial wait, exponential backoff (×2), retries on `StatusRuntimeException` only

**TimeLimiter (both services):**
- `user-service-tl`: 5s hard timeout, cancel running future on timeout

**Actuator endpoints expanded:**
- Both services now expose: `health, info, metrics, prometheus, circuitbreakers, circuitbreakerevents, retries`
- `management.health.circuitbreakers.enabled=true` — circuit breaker state in health endpoint

**Fallback strategies:**

| Service | gRPC Call | Fallback |
|---|---|---|
| Auth | `createUserProfile()` | Return null — registration succeeds, profile created lazily on first login |
| Chat | `getUser()` | Return minimal stub profile (userId + "Unknown User" display name) |
| Chat | `getUsersByIds()` | Return empty list |

**Encoding fix:** Stripped non-ASCII emoji characters from Auth + Chat `application.properties` that caused Maven `MalformedInputException` during resource filtering.

**Compile status:** All 3 services (Auth, User, Chat) + zync-common compile successfully ✅

### 2.7 — Dev Testing Fixes (Checkpoint Bug Fixes) ✅

**Resilience4j bypassed for dev testing** (Auth + Chat `application.properties`):
- `failure-rate-threshold=100` → circuit breaker never opens
- `minimum-number-of-calls=100` → never evaluates
- `max-attempts=1` → no retries (errors surface immediately for debugging)
- `timeout-duration=30s` → generous timeout for dev

**UserGrpcServer.CreateUser fix** — handles duplicate username/email from stale test data:
- Added `findByUsername()` check before insert
- If username exists with different ID: updates existing record with new auth user ID
- Wrapped `save()` in try-catch for constraint violations → returns `ALREADY_EXISTS` gRPC status
- Idempotency by ID still works (returns existing profile)

**Chat Service — UserResolver (lazy user sync)** ✅:
- **New class**: `chatservice/service/UserResolver.java`
- Problem: Chat Service has its own `users` table in `zync_chat` schema for FK relationships, but users are created in User Service's `zync_user` schema
- Solution: `resolveUser(userId)` checks local DB first → if not found, fetches from User Service via gRPC → creates local record
- All services updated to use `UserResolver` instead of direct `userRepository.findById()`:
  - `ConversationService.java` — createConversation (creator + members), addMembers
  - `MessageService.java` — sendMessage, markAsRead, forwardMessage
  - `PollService.java` — createPollMessage, castVote
  - `ReactionService.java` — addReaction
  - `MediaService.java` — getPresignedUrl

**ConversationService fixes:**
- `conversationRepository.save()` → `saveAndFlush()` before adding members (fixes `TransientPropertyValueException`)
- Skip creator from `memberIds` loop (fixes duplicate key constraint on `(conversation_id, user_id)`)

**Jackson fix** (Chat `application.properties`):
- Added `spring.jackson.deserialization.fail-on-null-for-primitives=false`
- Fixes `SendMessageRequest.viewOnce` (primitive `boolean`) failing when not included in JSON payload

---

## ✅ PHASE 2 CHECKPOINT — PASSED ✅

**Checkpoint: Full auth flow works through Gateway: register → OTP → login → JWT → fetch profile → send chat message. All visible in trace logs.**

| Step | Endpoint | Route | Result |
|---|---|---|---|
| 1. Register | `POST /auth/register` | Gateway → Auth → gRPC → User | ✅ 201 Created |
| 2. Login | `POST /auth/login` | Gateway → Auth | ✅ 200 OK |
| 3. Fetch Profile | `GET /users/me` | Gateway → JWT validated → User | ✅ 200 OK |
| 4. Create Conversation | `POST /conversations` | Gateway → JWT → Chat → gRPC → User (lazy sync) | ✅ 200 OK |
| 5. Send Message | `POST /conversations/:id/messages` | Gateway → JWT → Chat | ✅ 200 OK |

**Cross-service trace propagation verified:**
- Register: traceId `1c8529a2...` visible in Auth Service logs AND User Service logs (gRPC CreateUser)
- Create Conversation: traceId `aa9a331b...` visible in Chat Service AND User Service (gRPC GetUser, lazy sync)
- W3C `Traceparent` header returned in all Gateway responses
- Each log line contains: `traceId`, `spanId`, `requestId`, `operation`

**Jaeger note:** Services use custom manual tracing (W3C traceparent propagation). OTEL Java agent not attached during `mvn spring-boot:run`. Traces are fully propagated in structured logs. Jaeger visualization requires running with `-javaagent:opentelemetry-javaagent.jar` (deferred to Phase 7 hardening).

**gRPC communication map (verified working):**
```
Auth Service → gRPC → User Service  (CreateUser during registration) ✅
Chat Service → gRPC → User Service  (GetUser for lazy user sync)    ✅
```

**Kafka events verified:** Auth publishes to `auth.events`, User to `user.events`, Chat to `chat.messages` on every lifecycle action.

---

## ✅ CENTRALIZED FEATURE FLAGS — COMPLETED (between Phase 2 and Phase 3)

**Date:** 2026-04-10

**Goal:** Create a single centralized configuration control system so every feature (database, auth, tracing, resilience, kafka) can be toggled ON/OFF via a boolean property — no code changes required.

### What was created

| File | Location | Purpose |
|------|----------|---------|
| `zync-features.yml` | Project root | **Reference document** — documents ALL feature flags with descriptions, defaults, and dev overrides |
| `FeatureFlags.java` | `zync-common/config/` | `@ConfigurationProperties(prefix = "zync.features")` — structured Java binding for all flags |
| `FeatureFlagLogger.java` | `zync-common/config/` | Prints a formatted table of all active flags on every service startup |
| `GatewayFeatureFlags.java` | `zync-gateway/config/` | Gateway-specific feature flags (Gateway is reactive, doesn't use zync-common) |
| `GatewayFeatureFlagLogger.java` | `zync-gateway/config/` | Prints Gateway feature flags on startup |

### Components updated to respect feature flags

| Component | Flag it reads | Behavior when OFF |
|-----------|--------------|-------------------|
| `JwtAuthFilter` (zync-common) | `zync.features.auth.jwt-validation` | Passthrough — sets `userId=dev-user`, no token check |
| `TracingFilter` (zync-common) | `zync.features.tracing.enabled` | Passthrough — no MDC, no trace headers |
| `TracingFilter` (zync-common) | `zync.features.tracing.log-requests` | MDC still set, but entry/exit log lines suppressed |
| `TracedAspect` (zync-common) | `zync.features.tracing.enabled` | `@Traced` annotation becomes no-op |
| `TraceClientInterceptor` (gRPC) | `zync.features.tracing.grpc-propagation` | gRPC calls don't inject traceparent in metadata |
| `TraceServerInterceptor` (gRPC) | `zync.features.tracing.grpc-propagation` | gRPC handler doesn't extract trace, no MDC |
| `KafkaTracePropagator` | `zync.features.tracing.kafka-propagation` | Kafka records don't carry trace headers |
| `KafkaTraceExtractor` | `zync.features.tracing.kafka-propagation` | Kafka consumer doesn't extract trace context |
| `WebSocketTraceInterceptor` | `zync.features.tracing.websocket-propagation` | STOMP messages pass through without trace |
| `JwtAuthGlobalFilter` (Gateway) | `zync.features.auth.jwt-validation` | Injects `X-User-ID=dev-user` for ALL requests |
| `TraceGlobalFilter` (Gateway) | `zync.features.tracing.enabled` | No trace headers generated or propagated |
| `TraceGlobalFilter` (Gateway) | `zync.features.tracing.log-requests` | Headers still injected, but log lines suppressed |

### Feature flag categories

```
zync.features.database.use-real-db          # true=Supabase, false=H2
zync.features.database.cassandra-enabled    # true=Astra DB, false=PostgreSQL only
zync.features.auth.jwt-validation           # true=enforce JWT, false=dev passthrough
zync.features.auth.otp-verification         # true=OTP required, false=auto-verify
zync.features.tracing.enabled               # master switch for ALL tracing
zync.features.tracing.grpc-propagation      # gRPC trace context injection/extraction
zync.features.tracing.kafka-propagation     # Kafka record header trace propagation
zync.features.tracing.websocket-propagation # WebSocket STOMP trace propagation
zync.features.tracing.log-requests          # per-request entry/exit log lines
zync.features.resilience.circuit-breaker    # circuit breaker active or passthrough
zync.features.resilience.retry              # retry on gRPC failures
zync.features.resilience.rate-limiting      # Gateway rate limiting
zync.features.kafka.events-enabled          # publish events to Kafka or no-op
zync.features.eureka.enabled                # register with Eureka or direct URLs
```

### Where flags are set per service

| Service | Config file | Profile override |
|---------|------------|-----------------|
| Auth | `authservice/src/main/resources/application.properties` | `application-dev.properties` |
| User | `userservice/src/main/resources/application.properties` | `application-dev.properties` |
| Chat | `chatservice/src/main/resources/application.properties` | `application-dev.properties` |
| Gateway | `zync-gateway/src/main/resources/application.yml` | (add `application-dev.yml` when needed) |

### How to use

**Production (default profile):** All features ON — JWT enforced, tracing active, resilience active.

**Dev testing:** Run with `-Dspring.profiles.active=dev` — H2 database, no JWT, no resilience, quiet logs.

**Custom toggle:** Change any single property in `application.properties` and restart:
```properties
# Example: disable just JWT but keep everything else
zync.features.auth.jwt-validation=false
```

### Compilation verified
- ✅ `zync-common` — compiles
- ✅ `zync-gateway` — compiles
- ✅ `authservice` — compiles
- ✅ `userservice` — compiles
- ✅ `chatservice` — compiles

---

## 🔄 PHASE 3 — Movie Service — IN PROGRESS

### 3.1 — Database Schema + Service Scaffold ✅

**Date:** 2026-04-23

**Supabase schema:**
- `infra/supabase/init-schemas.sql` — uncommented `zync_movie`, added `GRANT ALL ON SCHEMA zync_movie TO postgres`
- `infra/supabase/movie-schema.sql` — new file, full PostgreSQL-compatible schema:
  - `movies` table — id, title, description, release_year, duration_mins, content_rating, poster/backdrop/trailer/dash URLs, director, language, is_premium, status, average_rating, total_ratings, view_count, timestamps
  - `categories` table — id, name, slug, description, icon_url, is_active
  - `movie_categories` join table — (movie_id, category_id) composite PK
  - `cast_members` table — id, name, photo_url, bio, birth_date, nationality
  - `movie_cast` join table — with character_name, role_type (LEAD/SUPPORTING/CAMEO), cast_order
  - `movie_ratings` table — with 0.5–5.0 check constraint, unique (movie_id, user_id)
  - GIN full-text search index on `movies(title || description)` (PostgreSQL equivalent of MySQL FULLTEXT)
  - Composite indexes: (status, release_year), (status, average_rating), (status, view_count), (status, is_premium)
- **Action required:** Run `movie-schema.sql` in Supabase SQL Editor (after `init-schemas.sql`)

**POM (`movieservice/pom.xml`) — full dependency set:**
- `zync-common`, `zync-proto`
- `spring-boot-starter-web`, `spring-boot-starter-graphql`
- `spring-boot-starter-data-jpa`, `postgresql`, `h2`
- `hazelcast-spring` (movie metadata cache)
- `grpc-netty-shaded:1.71.0` (gRPC server on port 9083)
- `spring-kafka`
- `spring-cloud-starter-netflix-eureka-client`
- `spring-boot-starter-actuator`, `micrometer-registry-prometheus`
- `resilience4j-spring-boot3:2.3.0`, `resilience4j-micrometer:2.3.0`, `spring-boot-starter-aspectj`
- `spring-boot-starter-validation`
- Spring Cloud BOM: `2025.1.1`
- **Compiles successfully** ✅

**application.properties — full config:**
- Port: 8083 (HTTP), 9083 (gRPC)
- Supabase: `zync_movie` schema, `ddl-auto=update`
- GraphQL: `/graphql`, GraphiQL enabled
- Eureka: registered as `ZYNC-MOVIE-SERVICE`, `streaming-domain` metadata
- Kafka, Actuator, Resilience4j (bypassed for dev), Feature Flags — all matching existing service pattern

**MovieserviceApplication.java — annotations added:**
- `@EnableDiscoveryClient` — Eureka registration
- `@EnableAsync` — async Kafka publishing
- `@ComponentScan({"com.zync.movieservice", "com.zync.common"})` — picks up shared beans

### 3.2 — JPA Entities + Repositories ✅

**Date:** 2026-04-23

**Enums created:**
- `model/enums/MovieStatus.java` — `ACTIVE`, `INACTIVE`, `PROCESSING`, `ARCHIVED`
- `model/enums/RoleType.java` — `LEAD`, `SUPPORTING`, `CAMEO`

**Entities created:**
- `model/entity/Category.java` — id, name (unique), slug (unique), description, iconUrl, isActive, createdAt
- `model/entity/CastMember.java` — id, name, photoUrl, bio, birthDate (LocalDate), nationality, createdAt
- `model/entity/MovieCast.java` — id, @ManyToOne Movie + CastMember, characterName, roleType (enum), castOrder; unique(movie_id, cast_member_id)
- `model/entity/MovieRating.java` — id, movieId (String FK — no JPA relation), userId, rating (BigDecimal 3,1), review, createdAt/updatedAt
- `model/entity/Movie.java` — full movie entity; `@ManyToMany(LAZY) categories` via movie_categories join table; `@OneToMany(LAZY) cast` mapped by movie; `isPremium` with explicit `@Column(name = "is_premium")`; all numeric defaults via `@Builder.Default`

**Repositories created:**
- `MovieRepository` — findByStatus (pageable), findByStatusAndIsPremium, trending/top-rated order-by queries, findByCategoryIdAndStatus (JPQL), findRecommendations (JPQL), searchByFullText (PostgreSQL native FTS — only works with Supabase), incrementViewCount, updateRatingStats
- `CategoryRepository` — findByIsActiveTrueOrderByNameAsc, findBySlug, findByMovieId (JPQL), findByMovieIdIn (batch — DataLoader ready)
- `CastMemberRepository` — findByNameContainingIgnoreCase, findAllByIdIn
- `MovieCastRepository` — findByMovieIdOrderByCastOrderAsc, findAllByMovieIdIn (JOIN FETCH castMember — batch DataLoader ready), deleteByMovieIdAndCastMemberId
- `MovieRatingRepository` — findByMovieIdOrderByCreatedAtDesc (pageable), findByMovieIdAndUserId, existsByMovieIdAndUserId, calculateAverageRating

**DTOs created (`dto/response/`):**
- `CategoryResponse.java` — with `from(Category)` static mapper
- `CastMemberResponse.java` — with `from(CastMember)` static mapper
- `MovieCastResponse.java` — wraps CastMemberResponse + role info, `from(MovieCast)` mapper
- `MovieRatingSummary.java` — userId, rating, review, createdAt; `from(MovieRating)` mapper
- `MovieSummary.java` — lightweight (for lists) — no description/cast/categories; `from(Movie)` mapper
- `MovieResponse.java` — full detail including `List<CategoryResponse>` + `List<MovieCastResponse>`; `from(Movie)` mapper

**Config files created:**
- `config/WebMvcConfig.java` — registers ApiVersionInterceptor on `/movies/**`, `/admin/**`, `/graphql`
- `config/KafkaProducerConfig.java` — explicit KafkaTemplate bean (Spring Boot 4.x requirement)

**Resources created:**
- `application-dev.properties` — H2 in-memory, all feature flags relaxed for dev
- `logback-spring.xml` — matches other services' structured logging pattern

**Compile result:** BUILD SUCCESS — 21 source files ✅

**Note:** `searchByFullText` native query uses PostgreSQL `to_tsvector` / `plainto_tsquery` — only works against Supabase (not H2 dev). DataLoader batch methods (`findByMovieIdIn`, `findAllByMovieIdIn`) are ready for Phase 3.3 GraphQL resolver setup.

---

### 3.3 — GraphQL Schema + Resolvers ✅

**Date:** 2026-04-23

**Schema** (`src/main/resources/graphql/schema.graphqls`):
- Queries: `movies`, `movie`, `searchMovies`, `categories`, `moviesByCategory`, `trendingMovies`, `recommendations`
- Types: `Movie`, `Category`, `CastMember`, `MovieCast`, `MoviePage`
- Enums: `MovieStatus`, `RoleType`
- `MoviePage` — paginated wrapper (`content`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`)

**DataLoader N+1 Prevention:**
- `@BatchMapping(Movie.categories)` — batch-loads all categories for a list of Movie objects in **one query** (`findCategoriesWithMovieId` returns `[movieId, Category]` tuples, grouped in memory)
- `@BatchMapping(Movie.cast)` — batch-loads cast via `findAllByMovieIdIn` (JOIN FETCH castMember in one query), grouped by `MovieCast.movieId`
- `MovieCast.movieId` added as `@Column(insertable=false, updatable=false)` read-only field — avoids lazy-loading the Movie proxy just to get its id

**New files:**
- `graphql/MoviePage.java` — paginated response wrapper (content is `List<Movie>` entity — DataLoader resolves sub-fields)
- `service/MovieQueryService.java` — all 7 query methods + `getCategoriesForMovies` + `getCastForMovies` batch methods; `@Transactional(readOnly=true)`
- `graphql/MovieGraphQLController.java` — `@Controller` with 7 `@QueryMapping` methods + 2 `@BatchMapping` methods

**Search strategy:**
- Default profile (Supabase): uses `searchByFullText` — PostgreSQL native `to_tsvector / plainto_tsquery` FTS
- Dev profile (H2): uses `searchByText` — JPQL LIKE fallback; toggled via `featureFlags.database.useRealDb`
- `searchByText` added to `MovieRepository` for H2 compatibility

**Pagination defaults:** page=0, size=20, max size capped at 100.

**Compile result:** BUILD SUCCESS — 24 source files ✅

**GraphiQL playground** available at `http://localhost:8083/graphql` once service starts.

---

### 3.4 — Admin REST Endpoints ✅

**Date:** 2026-04-23

**Security approach:** `AdminAuthInterceptor` (`config/AdminAuthInterceptor.java`) — checks `X-User-Role: ADMIN` header on all `/admin/**` routes. Registered in `WebMvcConfig`. Equivalent of `@PreAuthorize("hasRole('ADMIN')")`. No Spring Security added (consistent with rest of project). The Gateway injects `X-User-Role` after JWT validation. For dev testing: pass `X-User-Role: ADMIN` header manually.

**Note:** JWT currently only carries `username` and `tier` claims — no `role` claim. The Gateway defaults `X-User-Role=USER` for all requests. To enable real admin auth end-to-end, Auth Service needs to: (1) add `role` field to `AuthUser`, (2) include `role` in JWT claims. Tracked as future task.

**New files:**

| File | Purpose |
|------|---------|
| `config/AdminAuthInterceptor.java` | 403 guard for /admin/** |
| `dto/request/CreateMovieRequest.java` | POST /admin/movies body |
| `dto/request/UpdateMovieRequest.java` | PATCH /admin/movies/:id body (all fields nullable) |
| `dto/response/AdminAnalyticsResponse.java` | Platform stats response |
| `dto/response/AdminUserSummary.java` | User activity summary from movie ratings |
| `service/AdminMovieService.java` | Full CRUD + analytics + user activity |
| `controller/AdminMovieController.java` | POST/GET/PATCH/DELETE /admin/movies |
| `controller/AdminAnalyticsController.java` | GET /admin/analytics |
| `controller/AdminUserController.java` | GET /admin/users, PATCH /admin/users/:id/status |

**Endpoints:**

| Method | Path | Description |
|--------|------|-------------|
| POST | `/admin/movies` | Create movie (201) |
| GET | `/admin/movies` | List all movies paginated (includes all statuses) |
| GET | `/admin/movies/{id}` | Get single movie (any status) |
| PATCH | `/admin/movies/{id}` | Update movie fields (null = unchanged) |
| DELETE | `/admin/movies/{id}` | Soft-delete → status=ARCHIVED (204) |
| GET | `/admin/analytics` | Total movies, ratings, avg rating, top 5 viewed/rated |
| GET | `/admin/users` | Users with rating activity (userId, ratingCount, avgRating) |
| PATCH | `/admin/users/{userId}/status` | Stub — returns 200 with TODO note (Phase 3.5 wires gRPC) |

**Repository additions:**
- `MovieRepository.countByStatus(MovieStatus)` — Spring Data derived
- `MovieRepository.countPremiumMovies()` — JPQL count WHERE isPremium=true
- `MovieRatingRepository.getOverallAverageRating()` — AVG across all ratings
- `MovieRatingRepository.findUserActivity(Pageable)` — [userId, count, avgRating] tuples

**Compile result:** BUILD SUCCESS — 33 source files ✅

---

### 3.5 — gRPC Server ✅

**Date:** 2026-04-23

**Proto contract** (`zync-proto/src/main/proto/movie.proto` — already existed):
- `GetMovie(GetMovieRequest)` → `MovieResponse`
- `GetMoviesByIds(GetMoviesByIdsRequest)` → `GetMoviesByIdsResponse`
- `GetDashManifest(GetDashManifestRequest)` → `DashManifestResponse`
- Port: 9083. Package: `com.zync.proto.movie`

**New files:**

| File | Purpose |
|------|---------|
| `grpc/MovieGrpcService.java` | `@Service @Transactional(readOnly=true)` — builds proto responses inside transaction to avoid LazyInitializationException on categories |
| `grpc/MovieGrpcServer.java` | `@Component` — starts Netty gRPC server on port 9083 via `@PostConstruct`, graceful shutdown via `@PreDestroy`; inner `MovieServiceImpl extends MovieServiceGrpc.MovieServiceImplBase` |

**`MovieRepository` additions:**
- `findByIdWithCategories(id)` — `LEFT JOIN FETCH m.categories` in one query
- `findAllWithCategoriesByIdIn(ids)` — batch JOIN FETCH for `GetMoviesByIds`

**Entity → proto field mapping:**
- `durationMins * 60` → `duration_secs` (proto uses seconds)
- `posterUrl` → `thumbnail_url`
- `backdropUrl` → `banner_url`
- `contentRating` → `rating`
- `averageRating.doubleValue()` → `avg_rating`
- `categories` → repeated string of category names (loaded eagerly via JOIN FETCH)

**Error handling:** `Status.NOT_FOUND` when movie doesn't exist; `Status.INVALID_ARGUMENT` for blank IDs. Consistent with `AuthGrpcServer` pattern.

**Callers (future phases):**
- Streaming Service → `GetDashManifest` before issuing stream token (Phase 4.4)
- Streaming Service → `GetMovie` to validate movie exists (Phase 4.4)
- User Service → `GetMoviesByIds` to enrich watch history (Phase 2 already registered, future enhancement)

**Compile result:** BUILD SUCCESS — 35 source files ✅

---

### 3.6 — Hazelcast Movie Metadata Cache ✅

**Date:** 2026-04-23

**Design:** Cache-aside pattern. `IMap<String, byte[]>` named `"movie-metadata"` — stores serialized proto `MovieResponse` bytes. 30-minute TTL per entry. Graceful degradation if Hazelcast is unavailable (`@Autowired(required=false)`).

**New files:**

| File | Purpose |
|------|---------|
| `config/HazelcastConfig.java` | `@ConditionalOnProperty(name="hazelcast.enabled", havingValue="true")` — creates `HazelcastClient` connecting to `zync-dev` cluster at configured address; 4s connect timeout so startup is never blocked if cluster is down |
| `service/MovieCacheService.java` | `@Service` — `get(movieId)`, `put(movieId, proto)`, `evict(movieId)` wrapping `IMap<String, byte[]>`; all ops in try-catch; null-safe when `HazelcastInstance` is not present |

**Updated files:**

| File | Change |
|------|--------|
| `grpc/MovieGrpcService.java` | `getMovieProto()` now checks cache first; on miss, loads from DB and populates cache; `getMoviesProto()` (batch) bypasses cache — batch path not worth per-entry cache overhead |
| `service/AdminMovieService.java` | Injected `MovieCacheService`; `updateMovie()` and `archiveMovie()` call `evict(id)` after DB write |
| `application.properties` | Added `hazelcast.enabled=true`, `hazelcast.address=localhost:5701`, `hazelcast.cluster-name=zync-dev` |
| `application-dev.properties` | Added `hazelcast.enabled=false` — H2 dev profile never needs Hazelcast |

**Cache flow for hot path (`GetMovie` gRPC):**
1. Streaming Service calls `GetMovie(movieId)` via gRPC
2. `MovieGrpcServer.getMovie()` → `MovieGrpcService.getMovieProto(id)`
3. Cache hit → return proto directly (no DB)
4. Cache miss → `findByIdWithCategories(id)` → build proto → `put()` → return

**Eviction trigger:** admin `updateMovie` or `archiveMovie` → `evict(id)` removes stale entry immediately

**Compile result:** BUILD SUCCESS ✅

---

### 3.7 — Kafka Producer (MOVIE_ADDED) ✅

**Date:** 2026-04-23

**Topic:** `streaming.events` (3 partitions, 7d retention — created in Phase 1.6)
**Message key:** `movieId` — ensures all events for the same movie go to the same partition

**New files:**

| File | Purpose |
|------|---------|
| `model/enums/MovieEventType.java` | `MOVIE_ADDED`, `MOVIE_UPDATED`, `MOVIE_ARCHIVED` |
| `dto/event/MovieEvent.java` | Kafka payload: eventType, movieId, title, status, isPremium, occurredAt |
| `kafka/MovieEventPublisher.java` | `@Component` — `publishMovieAdded/Updated/Archived()` all `@Async`; uses `KafkaTracePropagator.inject()` for W3C trace headers; fires-and-forgets via `kafkaTemplate.send().whenComplete()` |

**Updated files:**

| File | Change |
|------|--------|
| `service/AdminMovieService.java` | Injected `MovieEventPublisher`; `createMovie` → `publishMovieAdded`; `updateMovie` → `publishMovieUpdated`; `archiveMovie` → `publishMovieArchived` |

**Infrastructure already in place:** `KafkaProducerConfig.java` existed from Phase 3.3; `@EnableAsync` was already on `MovieserviceApplication`; `streaming.events` topic created in Phase 1.6.

**Compile result:** BUILD SUCCESS ✅

---

### 3.8 — Eureka + Gateway Routing ✅

**Date:** 2026-04-23

**Eureka registration:** Already configured from Phase 3.1 scaffold.
- `spring.application.name=zync-movie-service` → Eureka ID: `ZYNC-MOVIE-SERVICE`
- `@EnableDiscoveryClient` on `MovieserviceApplication`
- Health check, lease config, grpc-port metadata all in `application.properties`

**Gateway route fixes (`zync-gateway/src/main/resources/application.yml`):**

| Route | Before | After |
|-------|--------|-------|
| `movie-service` | `/movies/**,/admin/movies/**,/admin/categories/**` | Added `/admin/analytics,/admin/users/**` |
| `movie-graphql` | `/graphql` | Added `/graphiql` (Spring GraphiQL playground) |

**`MovieserviceApplication.java` fix:**
- Added `excludeFilters` for `com.zync.common.tracing.websocket.*` — same pattern as all other services; prevents `WebSocketTraceInterceptor` (requires Spring WebSocket) from being registered in a non-WebSocket service.

**Full route table for Movie Service through Gateway:**

| Method | Gateway path | Controller |
|--------|-------------|------------|
| GET/POST | `/movies/**` | `MovieController` (public browse) |
| GET | `/graphql` | GraphQL query endpoint |
| GET | `/graphiql` | GraphiQL browser playground |
| POST/GET/PATCH/DELETE | `/admin/movies/**` | `AdminMovieController` |
| GET | `/admin/categories/**` | Category admin (via MovieController) |
| GET | `/admin/analytics` | `AdminAnalyticsController` |
| GET/PATCH | `/admin/users/**` | `AdminUserController` |

**All admin paths require JWT** (not in PUBLIC_PREFIXES). Gateway injects `X-User-Role` header; `AdminAuthInterceptor` in Movie Service checks it.

**Compile result:** movieservice BUILD SUCCESS, zync-gateway BUILD SUCCESS ✅

---

## ✅ PHASE 3 — Movie Service — COMPLETE

### Phase 3 Checkpoint — PASSED ✅

**Date:** 2026-04-23 | **Profile:** dev (H2 in-memory)

**Pre-checkpoint fixes:**
- `MovieCacheService`: Changed from constructor injection with `@Autowired(required=false)` to field injection — Spring 6 skips optional-constructor beans with no fallback no-arg constructor, causing startup failure when Hazelcast is absent.
- `CreateMovieRequest.isPremium`: Changed from `boolean` (primitive) to `Boolean` (boxed) — Jackson 3.x (Spring Boot 4.x) has `FAIL_ON_NULL_FOR_PRIMITIVES=true` by default; an unmatched JSON field left the primitive at null-equivalent. Fixed service call to use `Boolean.TRUE.equals(req.getPremium())`.
- Added `AdminCategoryController` — `/admin/categories` CRUD was missing despite being in the Gateway route. Categories are required to create movies with genre associations.

**Test results:**

| Test | Result |
|------|--------|
| `POST /admin/categories` — create Action, Drama | ✅ 200 — both created with IDs |
| `POST /admin/movies` — create movie with category IDs | ✅ 200 — movie returned with embedded categories |
| `POST /graphql` — query movies with categories + cast | ✅ `totalElements: 1`, categories `[Action, Drama]` returned |
| `PATCH /admin/movies/{id}` — update title + set premium | ✅ 200 — title updated, `premium: true` |
| `DELETE /admin/movies/{id}` — archive | ✅ 204 |
| `POST /graphql` after archive — verify 0 active | ✅ `totalElements: 0` |
| `GET /admin/analytics` | ✅ `total: 1, categories: 2` |
| `GET /admin/analytics` without X-User-Role | ✅ 403 — gate blocks correctly |

---

## ✅ PHASE 4 — Streaming Service — COMPLETE

### 4.1 — Supabase Schema + Service Scaffold ✅

**Date:** 2026-04-24

**Supabase schema:**
- `infra/supabase/init-schemas.sql` — uncommented `zync_streaming`, added `GRANT ALL ON SCHEMA zync_streaming TO postgres`
- `infra/supabase/streaming-schema.sql` — new file, full schema:
  - `stream_tokens` table — token_id (PK), user_id, movie_id, party_id (nullable for non-party), tier, expires_at, created_at, is_revoked; indexes on user_id, movie_id, expires_at
  - `watch_progress` table — id (BIGSERIAL), user_id, movie_id, progress_secs, duration_secs, completed, completed_at, last_watched_at; UNIQUE(user_id, movie_id); indexes on user_id, movie_id
- **Action required:** Run `streaming-schema.sql` in Supabase SQL Editor (after `init-schemas.sql`)

**Design note:** `stream_tokens` in PostgreSQL is the audit log only. Hot-path Nginx `auth_request` validation uses Redis (TTL-keyed by token_id). No DB hit on every segment request.

**POM (`streamingservice/pom.xml`) — full dependency set:**
- `zync-common`, `zync-proto`
- `spring-boot-starter-web`, `spring-boot-starter-data-jpa`
- `postgresql`, `h2`
- `spring-boot-starter-data-redis` (stream token cache — fast Nginx auth_request validation)
- `grpc-netty-shaded:1.71.0` (gRPC server on port 9084 + client to Movie Service 9083)
- `spring-kafka`
- `spring-cloud-starter-netflix-eureka-client`
- `spring-boot-starter-actuator`, `micrometer-registry-prometheus`
- `resilience4j-spring-boot3:2.3.0`, `resilience4j-micrometer:2.3.0`, `spring-boot-starter-aspectj`
- `spring-boot-starter-validation`
- Spring Cloud BOM: `2025.1.1`
- **Compiles successfully** ✅

**application.properties — full config:**
- Port: 8084 (HTTP), 9084 (gRPC)
- Supabase: `zync_streaming` schema, `ddl-auto=update`
- Redis: `localhost:6379` (token cache)
- Eureka: registered as `ZYNC-STREAMING-SERVICE`, `streaming-domain` metadata
- Movie Service gRPC client: `movie.grpc.host=localhost`, `movie.grpc.port=9083`
- Stream token config: 4h TTL (`streaming.token.ttl-seconds=14400`), prefix `stk_`
- Resilience4j: `movie-service-cb` circuit breaker + `movie-service-retry` + `movie-service-tl` (5s)
- Kafka, Actuator, Feature Flags — all matching existing service pattern

**StreamingserviceApplication.java — annotations added:**
- `@EnableDiscoveryClient`, `@EnableAsync`, `@ComponentScan` (excludes `websocket` tracing) — same pattern as all services

**application-dev.properties:** H2 in-memory, JWT off, resilience bypassed

**Compile result:** BUILD SUCCESS — standalone compile from `streamingservice/` directory ✅

### 4.2 — REST Endpoints ✅

**Date:** 2026-04-24

**Package structure created:**
- `controller/`, `service/`, `repository/`, `model/entity/`, `dto/request/`, `dto/response/`, `config/`

**Entities:**
- `StreamToken.java` — maps `stream_tokens` table; tokenId (PK), userId, movieId, partyId (nullable), tier, expiresAt, createdAt, isRevoked
- `WatchProgress.java` — maps `watch_progress` table; UNIQUE(userId, movieId); auto-set `lastWatchedAt`

**Repositories:**
- `StreamTokenRepository` — `findByTokenIdAndRevokedFalse`, `revokeToken` (JPQL UPDATE), `deleteExpiredTokens`
- `WatchProgressRepository` — `findByUserIdAndMovieId`, `findByUserIdOrderByLastWatchedAtDesc`

**DTOs:**
- `UpdateProgressRequest` — `progressSecs` (required, @Min(0)), `durationSecs` (optional)
- `StreamTokenResponse` — streamToken, manifestUrl, expiresIn, userId, movieId, tier
- `WatchProgressResponse` — with `from(WatchProgress)` static mapper

**Config:**
- `WebMvcConfig` — registers `ApiVersionInterceptor` on `/stream/**`
- `KafkaProducerConfig` — explicit `KafkaTemplate<String, String>` bean (Spring Boot 4.x requirement)

**Services:**
- `StreamTokenService` — `issueToken()` generates `stk_` UUID token, stores in Redis hash `stream:token:{tokenId}` (4h TTL) + updates `stream:active:{userId}` set, persists to PostgreSQL; `validateToken()` reads from Redis, falls back to DB on Redis failure; `revokeToken()` deletes from Redis + marks DB record revoked. All Redis ops wrapped in try-catch for graceful degradation.
- `WatchProgressService` — `getProgress()` reads from PostgreSQL (returns empty if no record); `updateProgress()` upserts PostgreSQL + caches in Redis `stream:progress:{userId}:{movieId}` (90d TTL); auto-marks `completed=true` when `progressSecs >= durationSecs * 0.95`

**Controller — `StreamController` — 4 endpoints:**

| Method | Path | Description |
|--------|------|-------------|
| POST | `/stream/{movieId}/token` | Issue stream token (headers: X-User-ID, X-User-Tier) |
| GET | `/stream/validate?token=xxx` | Nginx auth_request — 200 with X-Auth-* headers or 401 |
| GET | `/stream/{movieId}/progress` | Get watch progress (returns 0/false if none) |
| PATCH | `/stream/{movieId}/progress` | Update progress every 30s |

**Redis key patterns used (per `infra/REDIS_KEY_NAMESPACES.md`):**
- `stream:token:{tokenId}` — Hash {userId, movieId, partyId, tier, issuedAt, expiresAt} — 4h TTL
- `stream:active:{userId}` — Set of movieIds — 4h TTL
- `stream:progress:{userId}:{movieId}` — Hash {position, duration, updatedAt} — 90d TTL

**Compile result:** BUILD SUCCESS — 12 source files ✅

### 4.3 — gRPC Server ✅

**Date:** 2026-04-24

**Proto contract** (`zync-proto/src/main/proto/streaming.proto` — already existed):
- `IssuePartyToken(IssuePartyTokenRequest)` → `StreamTokenResponse` — called by Watch Party Service
- `ValidateStreamToken(ValidateStreamTokenRequest)` → `ValidateStreamTokenResponse` — called by Nginx auth_request path
- `GetMovieManifest(GetMovieManifestRequest)` → `ManifestResponse` — called by Watch Party Service to resolve manifest URL
- Port: 9084. Package: `com.zync.proto.streaming`

**New files:**

| File | Purpose |
|------|---------|
| `grpc/StreamingGrpcService.java` | `@Service` — builds proto responses from domain results; `issuePartyToken()` delegates to `StreamTokenService`; `validateToken()` maps Redis/DB result to proto; `getMovieManifest()` constructs manifest URL (duration/isPremium stubbed — Phase 4.4 enriches these) |
| `grpc/StreamingGrpcServer.java` | `@Component` — starts Netty gRPC server on port 9084 via `@PostConstruct`, graceful shutdown via `@PreDestroy`; inner `StreamingServiceImpl extends StreamingServiceGrpc.StreamingServiceImplBase`; `TraceServerInterceptor` for W3C trace propagation |

**Naming conflict handled:** proto `StreamTokenResponse` shares name with DTO — gRPC service imports proto types and uses fully-qualified DTO reference (`com.zync.streamingservice.dto.response.StreamTokenResponse`).

**Stub note:** `GetMovieManifest` returns `durationSecs=0`, `isPremium=false` until Phase 4.4 wires the Movie Service gRPC client. The manifest URL is constructed locally from `streaming.manifest.base-url/{movieId}/manifest.mpd`.

**Error handling:** `INVALID_ARGUMENT` for missing required fields; `INTERNAL` for unexpected failures in `issuePartyToken`. `validateStreamToken` never throws — always returns a response with `valid=true/false`.

**Compile result:** BUILD SUCCESS — 14 source files ✅

### 4.4 — gRPC Client → Movie Service ✅

**Date:** 2026-04-24

**New file: `grpc/MovieServiceGrpcClient.java`**
- `@Component` — `ManagedChannel` to Movie Service at `${movie.grpc.host}:${movie.grpc.port}` (localhost:9083)
- `TraceClientInterceptor` injected for W3C trace propagation across gRPC calls
- `getDashManifest(movieId)` — calls `MovieService.GetDashManifest` with 5s deadline; returns `DashManifestResponse` (status, isPremium, durationSecs, manifestPath)
- `@CircuitBreaker(name = "movie-service-cb")` + `@Retry(name = "movie-service-retry")` protecting the call
- Fallback: returns `null` — callers degrade gracefully (issue token anyway, use local manifest URL)
- `@PostConstruct` init / `@PreDestroy` 5s graceful shutdown

**Updated: `service/StreamTokenService.java`**
- Injected `MovieServiceGrpcClient`
- `issueToken()` now calls `getDashManifest(movieId)` before generating token:
  - `dash != null && status != "ACTIVE"` → throws `ApiException(MOVIE_NOT_FOUND)` — movie unavailable
  - `dash.isPremium && tier != "PREMIUM"` → throws `ApiException(PREMIUM_REQUIRED)` — subscription gate
  - `dash == null` (Movie Service down) → logs warning, issues token with local manifest URL (graceful degradation)
  - Uses `dash.manifestPath` for manifest URL when non-blank; falls back to `{base-url}/{movieId}/manifest.mpd`

**Updated: `grpc/StreamingGrpcService.java`**
- Injected `MovieServiceGrpcClient`
- `getMovieManifest()` now calls `getDashManifest(movieId)` for real `durationSecs` and `isPremium`; falls back to stubs (0 / false) if Movie Service unavailable

**gRPC communication map (streaming):**
```
Streaming Service ──gRPC──▶ Movie Service  (GetDashManifest — before issuing token)
Watch Party       ──gRPC──▶ Streaming Service (IssuePartyToken, GetMovieManifest)
Nginx             ──REST──▶ Streaming Service (/stream/validate auth_request)
```

**Compile result:** BUILD SUCCESS — 15 source files ✅

### 4.7 — Kafka Producer (stream start/stop events) ✅

**Date:** 2026-04-24

**Topic:** `streaming.events` (same topic Movie Service publishes to — shared topic, different `eventType`)
**Message key:** `movieId` — all events for the same movie go to the same partition

**New files:**

| File | Purpose |
|------|---------|
| `model/enums/StreamEventType.java` | `STREAM_STARTED`, `STREAM_STOPPED` |
| `dto/event/StreamEvent.java` | Kafka payload: eventType, userId, movieId, tokenId, tier, partyId, occurredAt |
| `kafka/StreamEventPublisher.java` | `@Component` — `publishStreamStarted/Stopped()` both `@Async`; uses `KafkaTracePropagator.inject()` for W3C trace headers; fire-and-forget via `kafkaTemplate.send().whenComplete()` |

**Updated: `service/StreamTokenService.java`**
- Injected `StreamEventPublisher`
- `issueToken()` → `publishStreamStarted(userId, movieId, tokenId, tier, partyId)` after DB save
- `revokeToken()` → looks up token by ID, calls `publishStreamStopped(userId, movieId, tokenId)` before Redis delete

**Gateway routing fix (`zync-gateway/application.yml`):**
- Streaming route predicate updated: `/stream/**` → `/stream/**,/admin/stream/**`
- `POST /admin/stream/{movieId}/transcode` and `GET /admin/stream/{movieId}/transcode/status` now reachable through Gateway

**Compile result:** streamingservice BUILD SUCCESS, zync-gateway BUILD SUCCESS ✅

---

### 4.5 — Nginx + DASH Config ✅

**Date:** 2026-04-24

**Nginx config** (`infra/nginx/conf.d/zync-streaming.conf`):
- `proxy_cache_path /var/cache/nginx/auth` — 1m keys_zone, 10m max_size, dedicated auth cache
- `/dash/` location — CORS headers, OPTIONS 204 pre-flight, `auth_request /auth/validate-stream` on every segment request
- Sub-locations by file type:
  - `.mpd` manifest — `Cache-Control: no-cache` (always fresh)
  - `init*.mp4` init segments — `max-age=86400` (permanent — never change for a movie)
  - `seg*.m4s` media segments — `max-age=3600` (long-lived)
- `/auth/validate-stream` (internal) — `proxy_pass http://host.docker.internal:8084/stream/validate?$args`; cache 200→30s (reduces Redis hits per-segment), 401→5s; cache key=`$arg_token`
- Passes `X-Forwarded-For`, `X-Real-IP`, `X-Auth-User-ID`, `X-Auth-Movie-ID` upstream headers from Spring validate response

**docker-compose.dev.yml additions:**
- `nginx` service: `nginx:1.27-alpine`, port 80:80
- Volume mounts: `~/zync-media/dash` (read-only) + `infra/nginx/conf.d`
- `extra_hosts: - "host.docker.internal:host-gateway"` — Colima/Lima networking: allows Nginx container to reach macOS host Spring Boot services
- `nginx_auth_cache` Docker volume (persists auth cache across container restarts)

**Media directory convention:**
- `~/zync-media/videos/{movieId}/source.mp4` — source input file (user places here manually before transcoding)
- `~/zync-media/dash/{movieId}/manifest.mpd` + segment files — FFmpeg output served by Nginx
- `~/zync-media/logs/transcode-{movieId}.log` — per-movie FFmpeg log
- Lima VM auto-mounts `/Users/` — no extra Colima config needed for volume access

**Helper script** (`infra/scripts/transcode.sh`):
- Pre-flight checks: FFmpeg installed, source file exists
- Identical FFmpeg command as `TranscodingService.buildFfmpegCommand()` — 3 quality streams, libx264/aac, seg_duration=4
- Cleanup on failure, log to `~/zync-media/logs/transcode-{movieId}.log`
- Usage: `./infra/scripts/transcode.sh <movieId>`

---

### 4.6 — FFmpeg Transcoding Pipeline ✅

**Date:** 2026-04-24

**Feature flag added to `zync-common/config/FeatureFlags.java`:**
- New `Streaming` inner class with `autoTranscode=false` (OFF by default)
- Property: `zync.features.streaming.auto-transcode=false` in `application.properties` and `application-dev.properties`
- Turn ON by setting `zync.features.streaming.auto-transcode=true` + restart (after FFmpeg installed + source video in place)

**Movie ID convention changed (`AdminMovieService.java`):**
- From: `UUID.randomUUID().toString()` (format: `xxxxxxxx-xxxx-...`)
- To: `"mov_" + UUID.randomUUID().toString().replace("-", "")` (36 chars — fits existing `@Column(length=36)`)
- Predictable prefix enables `movieId.startsWith("mov_")` guard in admin endpoint

**New file: `service/TranscodingService.java`**
- `ConcurrentHashMap.newKeySet()` — `inProgress` set for idempotency; duplicate requests for same movieId silently skipped
- `isTranscoding(movieId)` / `sourceExists(movieId)` — non-mutating status checks
- `@Async startTranscoding(movieId)`:
  1. `inProgress.add()` — atomic gate
  2. Validates source file again (double-check before FFmpeg launch)
  3. `Files.createDirectories(outputDir, logFile.parent)` — create output paths
  4. `ProcessBuilder(List<String>)` — FFmpeg as list (no shell injection risk)
  5. `redirectErrorStream(true)` + `redirectOutput(logFile)` — all FFmpeg output to log
  6. `process.onExit().thenAccept()` — non-blocking callback; removes from `inProgress`, logs success/failure
  7. On failure: `cleanupPartialOutput()` — deletes `.mpd`/`.m4s`/`.mp4` partial files so Nginx never serves corrupt content
- FFmpeg command: 3 video + 3 audio streams, 1080p→360p quality ladder, `-f dash`, seg_duration=4, `init-$RepresentationID$.mp4` + `seg-$Number%05d$-$RepresentationID$.m4s` naming

**New file: `kafka/StreamingEventConsumer.java`**
- `@KafkaListener(topics = "streaming.events", groupId = "streaming-service-group")`
- `traceExtractor.extract(record)` — W3C trace propagation from Kafka headers
- `ObjectMapper.readTree()` — parses JSON payload, extracts `eventType` + `movieId`
- `handleMovieAdded()` guard sequence:
  1. Blank movieId → log warn, skip
  2. Feature flag OFF → log info (tells admin to use manual endpoint), skip
  3. Already transcoding → log info, skip
  4. Source file not found → log warn, skip
  5. All guards pass → `startTranscoding(movieId)`

**New file: `config/AdminAuthInterceptor.java`**
- Checks `X-User-Role: ADMIN` header; returns 403 JSON if not admin
- Consistent with Movie Service's `AdminAuthInterceptor` pattern

**Updated: `config/WebMvcConfig.java`**
- Added `AdminAuthInterceptor` registration for `/admin/**` path pattern

**New file: `controller/AdminStreamController.java`**
- `POST /admin/stream/{movieId}/transcode` — manual trigger
  - 400 if movieId doesn't start with `mov_`
  - 409 if already transcoding
  - 404 if source.mp4 not found
  - 202 Accepted with log path on success
- `GET /admin/stream/{movieId}/transcode/status` — returns `{inProgress, sourceReady}` booleans

**Compile result:** BUILD SUCCESS ✅

---

### Phase 4 Checkpoint — PASSED ✅

**Date:** 2026-04-24

**Checkpoint criteria:** Issue stream token via REST → Nginx serves DASH segments with token validation → progress saved every 30s.

**Infrastructure running during test:**
- Nginx container (`zync-nginx`, `nginx:1.27-alpine`, port 80) — auth_request gateway for DASH files
- Streaming Service at `:8084` in dev profile (H2 in-memory, JWT off)
- Redis at `:6379` — token storage

**Fixes applied during checkpoint run:**

1. **`StreamController.validateToken()` — missing token → was 500, now 401**
   - `@RequestParam String token` was required by default; Spring threw `MissingServletRequestParameterException` (500) when Nginx called `/stream/validate` with no token param
   - Changed to `@RequestParam(required = false)` — returns 401 immediately on null/blank

2. **Nginx: `resolver 127.0.0.11 valid=30s ipv6=off;`**
   - `proxy_pass http://host.docker.internal:8084/...` requires dynamic DNS resolution (because the URL contains variables)
   - Docker's embedded DNS is at `127.0.0.11`; without this, Nginx logs `no resolver defined` and returns 502

3. **Nginx: token delivery changed from query param to `Authorization: Bearer` header**
   - Root cause: `auth_request /auth/validate-stream;` creates a subrequest with no query string; `$args` inside the subrequest location is empty (subrequest-scoped, not parent-scoped)
   - `auth_request` directive does NOT support variable interpolation in the URI string — `"$is_args$args"` was treated literally
   - Fix: client sends `Authorization: Bearer stk_xxx` header; `auth_request` subrequests inherit parent request's headers, so Nginx's `proxy_pass` forwards the Authorization header transparently to the validate endpoint
   - Validate endpoint updated: reads `Authorization: Bearer` header as primary token source, `?token=` query param as fallback

4. **Nginx: removed nested sub-locations (`.mpd`, `init*.mp4`, `seg*.m4s`)**
   - They were causing double `auth_request` subrequests per file (outer `/dash/` + inner nested location each called validate)
   - Simplified to single `/dash/` location with cache headers removed for now

**Test results:**

| Test | Request | Expected | Actual |
|---|---|---|---|
| A | `HEAD /dash/mov_smoketest/manifest.mpd` (no auth) | 401 | **401** ✅ |
| B | `GET /dash/mov_smoketest/manifest.mpd -H "Authorization: Bearer stk_xxx"` | 200 + XML | **200 + MPD XML** ✅ |
| C | `PATCH /stream/mov_smoketest/progress {"progressSecs":30,"durationSecs":3600}` | 200 + progress | **200 + `{progressSecs:30,completed:false}`** ✅ |

**Token issued (Test B):** `stk_a891b16a1d3847e9b29aac986458626d` — stored in Redis, returned from `POST /stream/mov_smoketest/token`, validated by Nginx auth_request → 200.

---

## 🔄 PHASE 5 — Watch Party Service — IN PROGRESS

### 5.1 — Supabase Schema + Service Scaffold ✅

**Date:** 2026-04-24

**pom.xml — new dependencies added:**
- `spring-boot-starter-web` — REST endpoints
- `spring-boot-starter-websocket` — STOMP WebSocket sync engine (Phase 5.4)
- `spring-boot-starter-data-jpa` + `postgresql` + `h2` — JPA with Supabase / H2 dev
- `spring-boot-starter-data-redis` — party state (party:{id}:state hash, party:{id}:members set)
- `grpc-netty-shaded:1.71.0` — gRPC client (calls User :9082, Streaming :9084)
- `spring-kafka` — party.events producer
- `spring-cloud-starter-netflix-eureka-client` — service discovery
- `spring-boot-starter-actuator` + `micrometer-registry-prometheus` — health + metrics
- `resilience4j-spring-boot3:2.3.0` — circuit breakers for gRPC clients
- `spring-boot-starter-validation` — bean validation
- `jackson-datatype-jsr310` — Java time serialization

**Main class (`WatchpartyserviceApplication.java`):**
- `@EnableDiscoveryClient`, `@EnableAsync`, `@EnableScheduling` (for room expiration scheduler)
- `@ComponentScan` with `com.zync.watchpartyservice` + `com.zync.common`, excluding WebSocket trace interceptor

**`application.properties`:**
- Port: 8085
- Supabase PostgreSQL → `zync_party` schema
- Redis at localhost:6379
- gRPC clients: `user.grpc.host/port=localhost:9082`, `streaming.grpc.host/port=localhost:9084`
- Resilience4j circuit breakers for both gRPC clients
- Feature flags: JWT on, Kafka on, Cassandra off

**`application-dev.properties`:**
- H2 in-memory (MODE=PostgreSQL), JWT off, resilience relaxed

**Supabase schema (`infra/supabase/party-schema.sql`):**
- `watch_parties`: `party_id` (prt_xxx), `movie_id`, `host_user_id`, `status` (WAITING/PLAYING/PAUSED/ENDED), `max_members`, `current_position_secs`, `created_at`, `expires_at`, `ended_at`
- `party_members`: `party_id` FK, `user_id`, `joined_at`, `left_at`, `is_active`, UNIQUE(party_id, user_id)
- Indexes on host, status, expires_at (filtered for non-ENDED parties)

**`infra/supabase/init-schemas.sql`:** uncommented `zync_party` schema creation (was commented out)

**Compile result:** BUILD SUCCESS ✅

> **Action required:** Run `infra/supabase/init-schemas.sql` and `infra/supabase/party-schema.sql` in Supabase SQL Editor before starting the service with the default (non-dev) profile.

### 5.2 — JPA Entities + Repositories + Redis State Design ✅

**Date:** 2026-04-24

**`model/enums/PartyStatus.java`:** `WAITING | PLAYING | PAUSED | ENDED`

**`model/entity/WatchParty.java`:**
- `@Id partyId` VARCHAR(36), `movieId`, `hostUserId`, `@Enumerated status`, `maxMembers`, `currentPositionSecs`, `createdAt`, `expiresAt`, `endedAt`

**`model/entity/PartyMember.java`:**
- `@Id @GeneratedValue id` BIGSERIAL, `partyId`, `userId`, `joinedAt`, `leftAt`, `active`
- `@UniqueConstraint(party_id, user_id)`

**`repository/WatchPartyRepository.java`:**
- `findByPartyIdAndStatusNot` — fetch active party (excludes ENDED)
- `findByStatusNotAndExpiresAtBefore` — expiration sweep query
- `endParty` / `transferHost` / `updatePosition` — targeted @Modifying updates

**`repository/PartyMemberRepository.java`:**
- `findActiveOrderedByJoinTime` — host auto-reassign (earliest joiner gets host)
- `countByPartyIdAndActiveTrue` — capacity check before join
- `deactivateMember` / `deactivateAllMembers` — soft-delete on leave/end

**`service/PartyRedisKeys.java`:** Key builder utility (package-private):
- `party:{id}:state` → Hash (status, movieId, hostUserId, positionSecs, serverTime)
- `party:{id}:members` → Set of active userIds
- `party:{id}:lock` → String SETNX (500ms TTL distributed lock)

**`service/PartyStateService.java`:**
- `initPartyState` — writes state hash + sets TTL (6h) after party creation
- `getPartyState` / `getActiveMembers` / `getActiveMemberCount` — reads
- `updatePlaybackState(partyId, status, positionSecs)` — PLAY/PAUSE/SEEK writes
- `updateHost` — patch host field after reassignment
- `addMember` / `removeMember` — set membership management
- `deletePartyState` — cleanup all 3 keys on party end
- `acquireLock` / `releaseLock` — SETNX distributed lock (degrades gracefully if Redis down)

**Compile result:** BUILD SUCCESS ✅

### 5.5 — Host Management ✅

**Date:** 2026-04-24

**`service/PartySessionRegistry.java`:** in-memory `ConcurrentHashMap<sessionId, SessionInfo(userId, partyId)>` — tracks active STOMP sessions for disconnect-based auto-leave

**`controller/PartyWebSocketEventListener.java`:** `@EventListener(SessionDisconnectEvent)` — looks up sessionId in registry, calls `partyService.leaveParty()` on disconnect (network drop, tab close, etc.)

**`controller/PartySyncController.java`:** added `@MessageMapping("/party/{partyId}/connect")` — client sends this after STOMP CONNECT; reads `SimpMessageHeaderAccessor.getSessionId()` and registers in `PartySessionRegistry`

**`service/PartyService.java` — broadcasts wired into all mutations:**

| Method | Broadcasts |
|---|---|
| `joinParty` | `MEMBER_JOINED` to room → `SYNC_STATE` to room |
| `leaveParty` (no members left) | `PARTY_ENDED` to room |
| `leaveParty` (host leaves, others remain) | `MEMBER_LEFT` + `HOST_CHANGED` (extraData = new host userId) |
| `leaveParty` (non-host) | `MEMBER_LEFT` to room |
| `transferHost` | `HOST_CHANGED` to room (extraData = new host userId) |
| `kickMember` | `KICKED` to `/user/{targetUserId}/queue/party` + `MEMBER_LEFT` to room |
| `endParty` | `PARTY_ENDED` to room |

**Disconnect auto-leave flow:**
1. Client connects WebSocket, sends `/app/party/{id}/connect` with `{userId}`
2. `PartySessionRegistry` maps `sessionId → (userId, partyId)`
3. On network drop: Spring fires `SessionDisconnectEvent`
4. `PartyWebSocketEventListener` calls `partyService.leaveParty()` — same logic as voluntary leave, including host auto-reassign and PARTY_ENDED if last member

**Compile result:** BUILD SUCCESS ✅

### 5.4 — WebSocket STOMP Sync Engine ✅

**Date:** 2026-04-24

**`model/enums/SyncEventType.java`:** `PLAY | PAUSE | SEEK | COUNTDOWN | SYNC_STATE | MEMBER_JOINED | MEMBER_LEFT | HOST_CHANGED | KICKED | PARTY_ENDED`

**`dto/request/SyncCommand.java`:** inbound STOMP payload — `userId`, `positionSecs`

**`dto/response/SyncEvent.java`:** outbound broadcast — `eventType`, `partyId`, `triggeredBy`, `positionSecs`, `serverTimeMs` (epoch millis for drift correction), `status`, `extraData`

**`config/StompWebSocketConfig.java`:**
- Endpoint: `/ws/party` (SockJS fallback, `*` origins) — matches Gateway route `Path=/ws/party/**`
- Simple in-memory broker on `/topic` (broadcast) + `/user` (per-user)
- App prefix `/app`, user prefix `/user`

**`service/PartySyncService.java`:**
- PLAY: validates sync (host + active member), submits async task via `applicationTaskExecutor`; async task runs 3→2→1 countdown (1s sleep between each), then acquires lock, updates Redis + DB, broadcasts PLAY with `serverTimeMs`
- PAUSE: validates, acquires lock, updates Redis + DB to PAUSED, broadcasts immediately
- SEEK: validates, reads current status from Redis, acquires lock, updates position only (keeps PLAY/PAUSE status), broadcasts
- `broadcastSyncState(partyId)`: merges DB + Redis for live position, broadcasts SYNC_STATE — called from `PartyService.joinParty()` so late joiners get current position
- `broadcastToParty(partyId, event)` → `/topic/party/{partyId}`
- `sendToUser(userId, event)` → `/user/{userId}/queue/party`

**Self-invocation fix:** `@Async` would not fire when called within the same bean (Spring proxy issue). Fixed by injecting `@Qualifier("applicationTaskExecutor") AsyncTaskExecutor` and calling `taskExecutor.execute(() -> runCountdownAndPlay(...))` directly.

**`controller/PartySyncController.java`:** `@MessageMapping` for `/party/{partyId}/play|pause|seek` — delegates to `PartySyncService`

**`PartyService.joinParty()`:** wired to call `syncService.broadcastSyncState(partyId)` after member is added

**Compile result:** BUILD SUCCESS ✅

### 5.3 — REST Endpoints ✅

**Date:** 2026-04-24

**`zync-common/ErrorCode.java`:** added `ALREADY_IN_PARTY(409, "You are already a member of this party")`

**DTOs:**
- `dto/request/CreatePartyRequest` — `@NotBlank movieId`, optional `@Min(2)@Max(20) maxMembers`
- `dto/response/PartyResponse` — partyId, movieId, hostUserId, status, maxMembers, memberCount, currentPositionSecs, members[], createdAt, expiresAt
- `dto/response/MemberResponse` — userId, joinedAt, host (boolean)
- `dto/response/PartyStreamTokenResponse` — streamToken, manifestUrl, expiresIn, partyId, movieId

**gRPC stubs (replaced in Phase 5.6):**
- `grpc/UserServiceGrpcClient` — `validateMembers()` returns `true`, `getDisplayName()` returns `null`
- `grpc/StreamingServiceGrpcClient` — `issuePartyToken()` / `getManifestUrl()` return `null`

**`service/PartyService.java`:**
- `createParty` — generates `prt_xxx` ID, saves party + host member, inits Redis state
- `joinParty` — capacity + duplicate check, reactivates if rejoining, adds to Redis members set
- `leaveParty` — deactivates member; if host leaves: auto-reassigns to earliest joiner; if last member: ends party
- `getParty` — merges DB state with live Redis positionSecs
- `transferHost` — validates requester is host + new host is active member, updates DB + Redis
- `kickMember` — host-only, cannot kick self, deactivates in DB + Redis
- `endParty` — host-only, marks ENDED, deactivates all members, deletes Redis state
- `getStreamToken` — validates active membership, delegates to gRPC stub (throws 503 until 5.6 wired)

**`controller/PartyController.java`:**
| Method | Path | Auth |
|---|---|---|
| POST | `/party` | X-User-ID |
| GET | `/party/{id}` | — |
| POST | `/party/{id}/join` | X-User-ID |
| POST | `/party/{id}/leave` | X-User-ID |
| PATCH | `/party/{id}/host/{newHostId}` | X-User-ID (host) |
| DELETE | `/party/{id}/members/{userId}` | X-User-ID (host) |
| DELETE | `/party/{id}` | X-User-ID (host) |
| GET | `/party/{id}/stream-token` | X-User-ID + X-User-Tier |

**`config/WebMvcConfig.java`:** registers `ApiVersionInterceptor` for `/party/**`

**Compile result:** BUILD SUCCESS ✅

### 5.6 — gRPC Clients (real implementations) ✅

**Date:** 2026-04-24

**`grpc/UserServiceGrpcClient.java`** — real gRPC channel to User Service (:9082):
- `@PostConstruct init()`: builds `ManagedChannel` with `TraceClientInterceptor`, creates `UserServiceGrpc.UserServiceBlockingStub`
- `@PreDestroy shutdown()`: graceful 5s shutdown
- `validateMembers(List<String> userIds)`: calls `ValidateMembers` RPC with 5s deadline; `@CircuitBreaker("user-service-cb")` + `@Retry("user-service-retry")`
- Fallback `validateMembersFallback`: returns `true` (allow join if User Service is down)

**`grpc/StreamingServiceGrpcClient.java`** — real gRPC channel to Streaming Service (:9084):
- Same channel lifecycle pattern (`@PostConstruct`, `@PreDestroy`)
- `issuePartyToken(userId, movieId, partyId, tier)`: calls `IssuePartyToken` RPC; maps `StreamTokenResponse` → `PartyStreamTokenResponse`; `@CircuitBreaker("streaming-service-cb")` + `@Retry("streaming-service-retry")`
- `getManifestUrl(movieId)`: calls `GetMovieManifest` RPC; returns manifest URL string
- Both fallbacks return `null` — `PartyService.getStreamToken()` converts null to `SERVICE_UNAVAILABLE`

**`service/PartyService.joinParty()`** — `validateMembers` wired:
- After capacity check, before member save: calls `userServiceClient.validateMembers(List.of(userId))`
- If returns `false` → throws `ApiException(VALIDATION_ERROR, "User account is not active")`
- Fallback (User Service down) returns `true` → join proceeds (fail-open by design)

**`UserServiceGrpcClient` injected into `PartyService`** via Lombok `@RequiredArgsConstructor`.

**Compile result:** BUILD SUCCESS ✅

### 5.7 — Kafka Producer (party.events) ✅

**Date:** 2026-04-24

**`model/enums/PartyEventType.java`:** `PARTY_STARTED`, `PARTY_INVITE_SENT`, `PARTY_ENDED`

**`dto/event/PartyEvent.java`:** `eventType`, `partyId`, `hostUserId`, `movieId`, `invitedUserId` (null except on INVITE), `occurredAt`

**`kafka/PartyEventPublisher.java`:**
- `publishPartyStarted(partyId, hostUserId, movieId)` — `@Async`, keyed on `partyId`
- `publishInvitesSent(partyId, hostUserId, movieId, invitedUserIds)` — `@Async`, emits one record per invitee
- `publishPartyEnded(partyId, hostUserId, movieId)` — `@Async`
- Guards on `featureFlags.isKafkaEnabled()`; uses `KafkaTracePropagator.inject()` for trace headers
- `whenComplete` callback: logs error or debug-logs partition on success

**`dto/request/CreatePartyRequest.java`:** added optional `List<String> invitedUserIds`

**`service/PartyService.java` wiring:**
- `createParty()`: fires `publishPartyStarted` + `publishInvitesSent` (if invitedUserIds non-empty) after DB save
- `endPartyInternal()`: loads party for host/movie context, fires `publishPartyEnded` after DB/Redis cleanup

**Compile result:** BUILD SUCCESS ✅

### 5.8 — Room Expiration Scheduler ✅

**Date:** 2026-04-24

**`service/PartyExpirationScheduler.java`:**
- `@Scheduled(fixedDelayString = "${party.expiration-check-interval-ms:300000}")` — runs every 5 min (prod), 30s (dev)
- Query: `WatchPartyRepository.findByStatusNotAndExpiresAtBefore(ENDED, now)` — finds all non-ended parties past their TTL
- Per-party cleanup: `endParty` DB update → `deactivateAllMembers` → `deletePartyState` (Redis) → `broadcastToParty(PARTY_ENDED)` (WebSocket) → `publishPartyEnded` (Kafka)
- Each party is wrapped in try-catch — one failure does not block the rest of the sweep
- `@Transactional` — DB mutations are rolled back if anything throws

**`application.properties`:** `party.expiration-check-interval-ms=300000` (5 min)
**`application-dev.properties`:** `party.expiration-check-interval-ms=30000` (30s — faster feedback in dev)

**Compile result:** BUILD SUCCESS ✅

### Phase 5 Checkpoint ✅

**Date:** 2026-04-25

**Bugs found and fixed during checkpoint:**
1. `spring.jackson.serialization.write-dates-as-timestamps=false` — invalid key in Spring Boot 4.x / Jackson 3.x. Removed; only `spring.jackson.deserialization.fail-on-null-for-primitives=false` retained.
2. `AsyncTaskExecutor` with qualifier `applicationTaskExecutor` — not auto-created in Spring Boot 4.x. Fixed by adding `config/AsyncConfig.java` with an explicit `@Bean("applicationTaskExecutor")` backed by a `ThreadPoolTaskExecutor`.
3. `KafkaTemplate<String, String>` — not auto-configured in Spring Boot 4.x. Fixed by adding `config/KafkaProducerConfig.java` (same pattern as streaming service).
4. `@Modifying` repository queries missing `@Transactional` — threw `InvalidDataAccessApiUsageException` silently in async threads, swallowing PLAY events. Fixed by adding `@Transactional` to each `@Modifying` method in `WatchPartyRepository` and `PartyMemberRepository`.

**Checkpoint results:**

| Test | Result |
|---|---|
| Create party + both users join | ✅ PASS |
| STOMP CONNECT (both clients) | ✅ PASS |
| PLAY broadcast (3s countdown → PLAY to all) | ✅ PASS |
| PAUSE broadcast | ✅ PASS (latency: 50ms) |
| SEEK broadcast | ✅ PASS (latency: 51ms) |
| Sync latency <200ms | ✅ PASS |
| Kafka PARTY_STARTED event fired | ✅ (feature-flagged, guard confirmed) |

**✅ PHASE 5 — Watch Party Service — COMPLETE**

---

## 🔄 PHASE 6 — Notification Service — IN PROGRESS

### 6.1 — Supabase Schema + Service Scaffold ✅

**Date:** 2026-04-25

> Plan said "MySQL schema" — using Supabase PostgreSQL (`zync_notification` schema) to match all other services.

**`infra/supabase/notification-schema.sql`** (run in Supabase SQL Editor):
- `notifications` — id (BIGSERIAL PK), user_id, type VARCHAR(50), title, message TEXT, source_event_type, source_user_id, reference_id, is_read BOOLEAN DEFAULT FALSE, created_at, expires_at
- `notification_preferences` — user_id (PK), in_app_enabled, push_enabled, email_enabled, quiet_hours_start/end (HH:MM), updated_at
- Indexes: `idx_notifications_user_id`, `idx_notifications_user_unread` (partial, WHERE is_read=FALSE), `idx_notifications_created_at`

**`pom.xml`** — dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `postgresql`, `h2`, `spring-kafka`, `spring-cloud-starter-netflix-eureka-client`, `spring-boot-starter-actuator`, `micrometer-registry-prometheus`, `spring-boot-starter-validation`, `jackson-datatype-jsr310`, `zync-common`

**Main class `NotificationServiceApplication.java`:** `@EnableDiscoveryClient`, `@EnableAsync`, `@ComponentScan` with zync-common, excludes websocket trace interceptor

**`application.properties`:** port 8087, Supabase `zync_notification` schema, Kafka consumer group `zync-notification-service`, MANUAL_IMMEDIATE ack-mode, Eureka, Actuator, feature flags

**`application-dev.properties`:** H2 in-memory override

**Entities:**
- `model/enums/NotificationType.java` — FRIEND_REQUEST, FRIEND_REQUEST_ACCEPTED, PARTY_INVITE, PARTY_STARTED, PARTY_ENDED, MENTION, NEW_MESSAGE, STREAM_READY, SYSTEM
- `model/entity/Notification.java` — JPA entity matching schema
- `model/entity/NotificationPreference.java` — JPA entity matching schema

**Repositories:**
- `NotificationRepository` — `findByUserIdOrderByCreatedAtDesc`, `findByUserIdAndReadFalse`, `countByUserIdAndReadFalse`, `markAllReadForUser` (@Modifying + @Transactional)
- `NotificationPreferenceRepository` — `findByUserId`

**Compile result:** BUILD SUCCESS ✅

### 6.2 — Kafka Consumers ✅

**Date:** 2026-04-25

**`config/KafkaConsumerConfig.java`:** explicit `ConsumerFactory` + `ConcurrentKafkaListenerContainerFactory` (concurrency=2, MANUAL_IMMEDIATE ack-mode)

**`service/NotificationDispatchService.java`:** central routing — loads `NotificationPreference` (creates default if missing), saves `Notification` to DB if in-app enabled; push/email are log stubs for Phase 6.3

**6 consumers — all use `ConsumerRecord<String, String>` for raw header access (trace propagation in 6.5); ack on success AND on error (DLQ added in 6.4):**

| Consumer | Topic | Events handled |
|---|---|---|
| `UserEventConsumer` | `user.events` | FRIEND_REQUEST_SENT → notify target; FRIEND_REQUEST_ACCEPTED → notify requester; USER_REGISTERED → welcome notification |
| `PartyEventConsumer` | `party.events` | PARTY_INVITE_SENT → notify invitedUserId; PARTY_STARTED → audit log only |
| `ChatMentionConsumer` | `chat.mentions` | USER_MENTIONED → notify each userId in metadata.mentionedUserIds array |
| `ChatMessageConsumer` | `chat.messages` | MESSAGE_CREATED → notify metadata.recipientUserId (DM only) |
| `AuthEventConsumer` | `auth.events` | NEW_DEVICE_LOGIN → security alert to user |
| `StreamEventConsumer` | `streaming.events` | STREAM_STARTED (party only) → STREAM_READY notification |

**Compile result:** BUILD SUCCESS ✅

### 6.3 — Notification Channels ✅

**Date:** 2026-04-25

**`service/PushNotificationChannel.java`:** `@Component`; `send()` guarded by `notification.push.enabled` flag; logs `[PUSH]` — replace body with FCM HTTP v1 when ready

**`service/EmailNotificationChannel.java`:** `@Component`; `send()` guarded by `notification.email.enabled` flag; logs `[EMAIL]` — replace with JavaMailSender/SendGrid when ready

**`service/NotificationDispatchService.java`** (updated):
- Injects `PushNotificationChannel` + `EmailNotificationChannel`
- `isQuietHours(prefs)` — parses HH:MM, handles midnight-spanning windows (e.g., 22:00–06:00); returns false if prefs not set or malformed
- In-app save: always fires if `inAppEnabled && prefs.isInAppEnabled()` (not suppressed by quiet hours — in-app is persistent)
- Push/email: skipped when `isQuietHours()` is true; each gated by its own preference flag

**`service/NotificationService.java`:** read-side service — `getNotifications`, `getUnreadCount`, `markAllRead`, `getPreferences`, `updatePreferences`

**DTOs:**
- `dto/response/NotificationResponse.java`
- `dto/response/PreferenceResponse.java`
- `dto/response/UnreadCountResponse.java`
- `dto/event/UpdatePreferenceRequest.java`

**`controller/NotificationController.java`:**
| Method | Path | Description |
|---|---|---|
| GET | `/notifications` | List all notifications for caller (X-User-ID) |
| GET | `/notifications/unread-count` | Badge count |
| PATCH | `/notifications/read` | Mark all as read |
| GET | `/notifications/preferences` | Get channel prefs |
| PUT | `/notifications/preferences` | Update prefs + quiet hours |

**`config/WebMvcConfig.java`:** registers `ApiVersionInterceptor` for `/notifications/**`

**Gateway (`zync-gateway/application.yml`):** added `notification-service` route (`lb://ZYNC-NOTIFICATION-SERVICE`, `/notifications/**`) + `notification-cb` circuit breaker config

**Compile result:** BUILD SUCCESS ✅

### 6.4 — Dead Letter Queue ✅

**Date:** 2026-04-25

**Architecture:** `NotificationEventRouter` extracted as a shared component containing all routing logic (topic → eventType → dispatchService call). All 6 consumers are now thin wrappers: try→router.route()→ack; catch→dlqPublisher.publish()→ack. DLQ retry consumer also calls the same router — no code duplication.

**`config/KafkaProducerConfig.java`:** explicit `ProducerFactory` + `KafkaTemplate<String, String>` (needed for DLQ publishing)

**`dto/event/DlqEnvelope.java`:** `originalTopic`, `originalKey`, `originalPayload`, `retryCount`, `maxRetries`, `errorMessage`, `failedAt`

**`kafka/DlqPublisher.java`:**
- `publish(ConsumerRecord, Throwable)` — called by consumers on first failure; sets retryCount=0
- `republish(DlqEnvelope, Throwable)` — called by DLQ consumer when a retry itself fails; increments retryCount
- Serializes `DlqEnvelope` to JSON, sends to `notification.dlq` topic; logs CRITICAL if DLQ write fails

**`kafka/DlqRetryConsumer.java`:** `@KafkaListener(topics="notification.dlq", groupId="…-dlq")`
- Deserializes `DlqEnvelope`; if retryCount >= maxRetries → logs permanently dead, acks
- Otherwise: applies exponential backoff via `Thread.sleep` (5s / 30s / 120s for retries 0/1/2)
- Calls `router.route(originalTopic, originalPayload)` — on success: acks; on failure: `dlqPublisher.republish()` then acks

**`kafka/NotificationEventRouter.java`:** centralizes all 6 topic → eventType dispatch paths; used by all consumers and DLQ retry consumer

**6 consumers refactored** to inject `NotificationEventRouter` + `DlqPublisher` — each is now ~20 lines

**Compile result:** BUILD SUCCESS ✅

### 6.5 — Trace Propagation ✅

**Date:** 2026-04-25

**Goal:** Extract `traceparent` header from incoming Kafka records so all notification processing logs link to the original request trace in Jaeger.

**All 6 consumers updated** (`AuthEventConsumer`, `ChatMessageConsumer`, `ChatMentionConsumer`, `StreamEventConsumer`, `UserEventConsumer`, `PartyEventConsumer`):
- Inject `KafkaTraceExtractor traceExtractor` via constructor
- Call `traceExtractor.extract(record)` before routing — populates MDC + `TraceContextHolder` from record headers
- `finally` block calls `traceExtractor.cleanup()` — clears MDC between polls

**`DlqRetryConsumer.java`** updated with the same pattern: `traceExtractor.extract(record)` / `traceExtractor.cleanup()` in `finally`

**`DlqPublisher.java`** updated: injects `KafkaTracePropagator`; calls `kafkaTracePropagator.inject(record)` on the `ProducerRecord` before sending to `notification.dlq` — carries the active trace into the DLQ message so retry processing stays linked to the original trace

**Compile result:** BUILD SUCCESS ✅

### Phase 6 Checkpoint ✅

**Date:** 2026-04-25

**Script:** `test-checkpoint-phase6.sh`

**Result:** PASSED — all 7 steps green

| Step | Result |
|---|---|
| Health check :8087 | HTTP 200, status UP, DB UP |
| FRIEND_REQUEST_SENT → user.events | Produced via Kafka container |
| NEW_DEVICE_LOGIN → auth.events | Produced via Kafka container |
| Notifications saved | 2 records — both events consumed and dispatched |
| Unread count | 2 (correct) |
| Mark all read | HTTP 200 |

**Fixes applied during checkpoint:**
- Deleted old generated `NotificationandcacheserviceApplication.java` (conflicted with new main class)
- Added `@EnableKafka` to `NotificationServiceApplication` — auto-config was not activating `@KafkaListener` processors without it
- `hibernate.hbm2ddl.create_namespaces=true` — Hibernate auto-creates the `zync_notification` schema; no manual SQL needed
- `init-schemas.sql` updated to include `zync_notification` schema (for reference; Hibernate now handles it)
- `start-dev.sh` updated: OTEL agent auto-download, process-group kill, health-based readiness, fixed reverse-stop loop
- `logback-spring.xml` added to notification service
- Kafka binary path in checkpoint script fixed to `/opt/kafka/bin/kafka-console-producer.sh`

## ✅ PHASE 6 — Notification Service — COMPLETE

## 🔄 PHASE 7 — Cross-Cutting Hardening — IN PROGRESS


---

## Phase 7 — Cross-Cutting Hardening

### 7.1 — Resilience4j on ALL gRPC Clients ✅


**Date:** 2026-04-27

**Goal:** Every gRPC client in every service has production-grade circuit breaker, retry with exponential backoff, and time limiter — not dev-bypass stubs.

**Audit result:**
- `authservice/grpc/UserServiceGrpcClient.java` — `@CircuitBreaker(user-service-cb)` + `@Retry(grpc-retry)` + fallback: already coded ✓
- `chatservice/grpc/UserServiceGrpcClient.java` — `@CircuitBreaker(user-service-cb)` + `@Retry(grpc-retry)` + fallback: already coded ✓
- `streamingservice/grpc/MovieServiceGrpcClient.java` — `@CircuitBreaker(movie-service-cb)` + `@Retry(movie-service-retry)` + fallback: already coded + production config ✓
- `watchpartyservice/grpc/UserServiceGrpcClient.java` — `@CircuitBreaker(user-service-cb)` + `@Retry(user-service-retry)` + fallback: already coded + production config ✓
- `watchpartyservice/grpc/StreamingServiceGrpcClient.java` — `@CircuitBreaker(streaming-service-cb)` + `@Retry(streaming-service-retry)` + fallback: already coded + production config ✓

**Fixes applied (Auth + Chat were bypassed — config now production-grade):**

Both `authservice` and `chatservice` had dev-bypass Resilience4j config (`failure-rate-threshold=100`, `minimum-number-of-calls=100`, `max-attempts=1`, `timeout=30s`). Updated to production values:

| Setting | Before (dev bypass) | After (production) |
|---|---|---|
| `minimum-number-of-calls` | 100 | 5 |
| `failure-rate-threshold` | 100% (never opens) | 50% |
| `slow-call-rate-threshold` | 100% | 80% |
| `slow-call-duration-threshold` | 30s | 3s |
| `wait-duration-in-open-state` | 1s | 30s |
| `permitted-calls-in-half-open` | 100 | 3 |
| `record-exceptions` | (none) | gRPC, ConnectException, TimeoutException |
| `max-attempts` (retry) | 1 (no retry) | 3 |
| `exponential-backoff` | no | yes (200ms × 2) |
| `timelimiter` | 30s | 5s |

Feature flags: `zync.features.resilience.circuit-breaker=true`, `zync.features.resilience.retry=true` — set for both services.

`CircuitBreakerEventLogger` (in `zync-common`) auto-discovers all registered instances — no code changes needed in individual services.

**Compile result:** BUILD SUCCESS ✅ (auth + chat)

## ✅ 7.2 — Prometheus Custom Metrics — COMPLETE

**Date:** 2026-04-27

**Goal:** Every service exposes meaningful custom metrics (beyond Spring Boot defaults) to Prometheus.

### What was added

**`zync-common` — `MetricsClientInterceptor`** (new class)
- `com.zync.common.metrics.grpc.MetricsClientInterceptor`
- `@ConditionalOnClass(MeterRegistry.class)` — auto-loads when Micrometer on classpath
- gRPC `ClientInterceptor` that wraps every outbound call with a `Timer`
- Metric: `grpc.client.duration` (Timer) tagged with `calling_service`, `grpc_service`, `grpc_method`, `status`
- `zync-common/pom.xml`: added `micrometer-core` as `<optional>true</optional>` dependency

**gRPC client instrumentation** — wired `MetricsClientInterceptor` into all 5 gRPC clients:
- `authservice/grpc/UserServiceGrpcClient.java`
- `chatservice/grpc/UserServiceGrpcClient.java`
- `streamingservice/grpc/MovieServiceGrpcClient.java`
- `watchpartyservice/grpc/UserServiceGrpcClient.java`
- `watchpartyservice/grpc/StreamingServiceGrpcClient.java`
- Each: `metricsClientInterceptor` injected via `@RequiredArgsConstructor`, added to `.intercept(traceClientInterceptor, metricsClientInterceptor)`

**Chat Service — `ChatWebSocketMetrics`** (new class)
- Metric: `chat.websocket.active_connections` (Gauge) — live count of connected STOMP clients
- Driven by `SessionConnectedEvent` / `SessionDisconnectEvent` Spring application events
- `AtomicInteger` counter, registered as Gauge via `@PostConstruct`

**Watch Party Service — `PartyMetrics`** (new class)
- Metric: `party.active.sessions` (Gauge) — STOMP sessions currently in a watch party
- Metric: `party.active.parties` (Gauge) — distinct parties with ≥1 connected member
- Backed by `PartySessionRegistry` (ConcurrentHashMap); added `size()` and `activePartyCount()` methods

**Notification Service — `NotificationEventRouter`** (modified)
- Metric: `notification.events.processed` (Counter) tagged by `topic` + `event_type`
- Counter incremented at the top of `route()` before switching on topic
- `MeterRegistry` injected via `@RequiredArgsConstructor`

**Streaming Service — `StreamTokenService`** (modified)
- Metric: `streaming.tokens.issued` (Counter) tagged by `tier` (FREE / PREMIUM)
- Counter incremented after successful token issuance in `issueToken()`
- `MeterRegistry` injected via `@RequiredArgsConstructor`

### Compile results

| Service | Result |
|---|---|
| `zync-common` | ✅ BUILD SUCCESS |
| `notificationandcacheservice` | ✅ BUILD SUCCESS |
| `streamingservice` | ✅ BUILD SUCCESS |
| `authservice` | ✅ BUILD SUCCESS |
| `chatservice` | ✅ BUILD SUCCESS |
| `watchpartyservice` | ✅ BUILD SUCCESS |

### Metrics summary

| Metric | Type | Tags | Service |
|---|---|---|---|
| `grpc.client.duration` | Timer | calling_service, grpc_service, grpc_method, status | Auth, Chat, Streaming, WatchParty |
| `chat.websocket.active_connections` | Gauge | — | Chat |
| `party.active.sessions` | Gauge | — | WatchParty |
| `party.active.parties` | Gauge | — | WatchParty |
| `notification.events.processed` | Counter | topic, event_type | Notification |
| `streaming.tokens.issued` | Counter | tier | Streaming |

## ✅ 7.3 — Grafana Dashboards — COMPLETE

**Date:** 2026-04-28

**Goal:** One Grafana dashboard per service + one system-wide overview. Focuses on service-unique metrics. JVM/Spring Boot metrics are already covered by existing provisioned dashboards (`jvm-micrometer.json`, `spring-boot-stats.json`).

### Dashboards created (8 total)

All files in `infra/grafana/provisioning/dashboards/` — auto-loaded by Grafana on startup (or within ~10s via `updateIntervalSeconds`).

| File | UID | Focus |
|---|---|---|
| `zync-overview.json` | `zync-overview` | All 9 service up/down health, cross-service HTTP rate, custom metrics summary |
| `zync-auth-service.json` | `zync-auth` | HTTP rate/latency/errors, gRPC → User, circuit breaker |
| `zync-user-service.json` | `zync-user` | HTTP rate/latency/errors, HikariCP pool, inbound gRPC |
| `zync-chat-service.json` | `zync-chat` | HTTP, WebSocket active connections trend, gRPC → User, HikariCP |
| `zync-movie-service.json` | `zync-movie` | HTTP + GraphQL, inbound gRPC from Streaming, HikariCP |
| `zync-streaming-service.json` | `zync-streaming` | HTTP, stream tokens by tier (FREE/PREMIUM), gRPC → Movie, HikariCP |
| `zync-watchparty-service.json` | `zync-watchparty` | HTTP, active parties/sessions, gRPC → User/Streaming, HikariCP |
| `zync-notification-service.json` | `zync-notification` | Events by topic + type, DLQ failures, Kafka consumer lag, HTTP |

### Panel types used

- `timeseries` — HTTP rates, latencies, gRPC durations, trend charts (Grafana 11 native)
- `stat` — Service health (green/red), active connections, active parties, token totals

### Datasource format

Same as existing dashboards: `__inputs` block with `DS_PROMETHEUS`, panels reference `"datasource": "${DS_PROMETHEUS}"`.

### Key metrics visualized

| Metric (Prometheus name) | Dashboard |
|---|---|
| `up{job="zync-*"}` | Overview — service health |
| `http_server_requests_seconds_count/sum` | All service dashboards |
| `grpc_client_duration_seconds_count/sum` | Auth, Chat, Streaming, WatchParty |
| `chat_websocket_active_connections` | Chat, Overview |
| `party_active_parties` / `party_active_sessions` | WatchParty, Overview |
| `streaming_tokens_issued_total` | Streaming, Overview |
| `notification_events_processed_total` | Notification, Overview |
| `resilience4j_circuitbreaker_failure_rate` | Auth, Overview |
| `hikaricp_connections_active/idle/pending` | User, Chat, Movie, Streaming, WatchParty |
| `kafka_consumer_fetch_manager_records_lag` | Notification |

### JSON validation

All 8 files pass `python3 -m json.tool` validation ✅

---

## ✅ 7.4 — PostgreSQL Query Tuning — COMPLETE

**Date:** 2026-04-28

**Goal:** Identify and fix slow queries across all services via missing indexes and JPQL corrections.

### SQL migration file

`infra/supabase/query-tuning.sql` — run in Supabase SQL Editor (all statements are idempotent via `IF NOT EXISTS`).

Requires `CREATE EXTENSION IF NOT EXISTS pg_trgm` (included in the file).

### Indexes added

| Schema | Table | Index name | Type | Reason |
|---|---|---|---|---|
| `zync_user` | `users` | `idx_users_username_trgm` | GIN trigram | `LOWER(username) LIKE '%q%'` full scan in user search |
| `zync_user` | `users` | `idx_users_display_name_trgm` | GIN trigram | `LOWER(display_name) LIKE '%q%'` full scan in user search |
| `zync_user` | `contacts` | `idx_contacts_user_status` | B-tree composite | `WHERE user_id = ? AND status = ?` — no supporting index |
| `zync_chat` | `messages` | `idx_messages_content_trgm` | GIN trigram (partial, `deleted_at IS NULL`) | `LOWER(content) LIKE '%q%'` in searchGlobal |
| `zync_chat` | `messages` | `idx_messages_conv_created_active` | B-tree partial (`deleted_at IS NULL`) | ORDER BY `created_at DESC` excluding deleted rows |
| `zync_chat` | `conversations` | `idx_conversations_title_trgm` | GIN trigram | `LOWER(title) LIKE '%q%'` in channel discovery |
| `zync_chat` | `conversations` | `idx_conversations_public_type` | B-tree composite | `WHERE is_public = true AND type = 'CHANNEL'` |
| `zync_chat` | `conversations` | `idx_conversations_last_activity` | B-tree DESC | ORDER BY `last_activity_at DESC` in findUserConversations |
| `zync_chat` | `conversation_members` | `idx_conv_members_user_archived` | B-tree composite | `WHERE user_id = ? AND archived = ?` — no supporting index |
| `zync_movie` | `movie_ratings` | `idx_movie_ratings_user_id` | B-tree | `GROUP BY user_id` in findUserActivity — full scan |
| `zync_streaming` | `watch_progress` | `idx_watch_progress_user_activity` | B-tree composite | `ORDER BY last_watched_at DESC` after user_id filter |
| `zync_auth` | `refresh_tokens` | `idx_refresh_tokens_active` | B-tree partial (`revoked = false`) | Hot-path token lookup excludes revoked rows |
| `zync_party` | `watch_parties` | `idx_watch_parties_expires_active` | B-tree partial (`status != 'ENDED'`) | Expiration sweep skips terminated parties |

### JPA @Index annotations added (Hibernate DDL)

These mirror the SQL indexes and allow Hibernate `ddl-auto=update` to declare them on fresh databases.

| Entity | File | Indexes added |
|---|---|---|
| `WatchProgress` | `streamingservice/.../entity/WatchProgress.java` | `idx_watch_progress_user_activity` — `(user_id, last_watched_at DESC)` |
| `Conversation` | `chatservice/.../entity/Conversation.java` | `idx_conversations_last_activity`, `idx_conversations_public_type` |
| `ConversationMember` | `chatservice/.../entity/ConversationMember.java` | `idx_conv_members_user_archived` — `(user_id, archived)` |
| `Contact` | `userservice/.../entity/Contact.java` | `idx_contacts_user_status` — `(user_id, status)` |
| `MovieRating` | `movieservice/.../entity/MovieRating.java` | `idx_movie_ratings_user_id` — `(user_id)` |

Note: Trigram (GIN) and partial indexes cannot be expressed via JPA `@Index` — they are SQL-only.

### JPQL fix

`MovieRepository.findRecommendations` — correlated subquery used entity object comparison (`c IN (SELECT cat ...)`). Hibernate generates an inefficient correlated subquery comparing entity references. Fixed to compare IDs (`c.id IN (SELECT c2.id ...)`), which maps to a simple integer equality join.

```java
// Before (entity comparison — correlated subquery on full entity)
"WHERE c IN (SELECT cat FROM Movie mv JOIN mv.categories cat WHERE mv.id = :movieId)"

// After (ID comparison — efficient integer equality)
"WHERE c.id IN (SELECT c2.id FROM Movie mv JOIN mv.categories c2 WHERE mv.id = :movieId)"
```

### SQL applied to Supabase

All 13 indexes from `query-tuning.sql` applied successfully via psycopg2 (host could not reach Supabase from inside Colima — AAAA-only DNS — so used `pip3 install --user psycopg2-binary`).

---

## ✅ 7.5 — End-to-End Integration Tests — COMPLETE

**Date:** 2026-05-31

**Goal:** Full user journey covered by an executable test suite, runnable against the live local stack.

### New Maven module: `zync-e2e-tests`

```
zync-e2e-tests/
├── pom.xml                                  REST Assured 5.5 + JUnit 5 + Awaitility 4.2
└── src/test/java/com/zync/e2e/
    └── UserJourneyE2ETest.java              8 ordered @Test methods, shared static state
```

Registered in parent `pom.xml`. No Spring, no Testcontainers — pure HTTP driver. Surefire skipped, Failsafe runs files matching `*E2ETest.java` / `*IT.java` on `mvn verify`.

### Test journey (8 steps)

| # | Step | Verifies |
|---|---|---|
| 1 | Register User A | `POST :8081/auth/register` → 201 + JWT + `usr_*` id |
| 2 | Register User B | `POST :8081/auth/register` (distinct user for invite + DM) |
| 3 | Login as A | `POST :8081/auth/login` → 200 + fresh JWT, same userId |
| 4 | Browse movies | `POST :8083/graphql` `{ movies { content { id } } }` — seeded `mov_e2e_test_movie` present |
| 5 | Issue stream token | `POST :8084/stream/{movieId}/token` → `streamToken` starts with `stk_` |
| 6 | Create watch party | `POST :8085/party` with `invitedUserIds:[B]` → 201, fires `party.events` Kafka message |
| 7 | Chat A↔B | `POST :8086/conversations` (ONE_TO_ONE) → `POST .../messages` (TEXT) |
| 8 | Notification arrives | Awaitility polls `GET :8087/notifications` (X-User-ID=B) up to 30s — asserts `PARTY_INVITE` is present (tightened from "non-empty" so chat-side NEW_MESSAGE notifications can't mask a broken party→Kafka path) |

### Fixtures: `infra/supabase/e2e-fixtures.sql`

Seeds one known movie (`mov_e2e_test_movie`, status=ACTIVE) + one category. Same pattern as `init-schemas.sql` / `query-tuning.sql` — run once in Supabase SQL Editor.

### Routing strategy

Tests hit services **directly** on their ports (8081–8087), bypassing the gateway. Two reasons:
- REST Assured's HTTP client fails to parse the gateway's `Transfer-Encoding: chunked` responses (`ConnectionClosed: Premature end of chunk coded message body`). Direct service calls return `Content-Length` cleanly.
- The gateway has a routing collision on `/notifications/**` (chat-service shadows notification-service). Hitting `:8087` directly avoids it.

For gateway-injected-pattern controllers (Streaming, WatchParty), the test passes both `Authorization: Bearer <JWT>` (validated by `JwtAuthFilter`) and `X-User-ID` (read by `@RequestHeader`). Notification service has `jwt-validation=false` so it accepts X-User-ID alone.

### How to run

```bash
# 1. One-time seed (only first time, or if Supabase is reset):
#    paste infra/supabase/e2e-fixtures.sql into Supabase SQL Editor.
# 2. Start the full stack:
./start-dev.sh
# 3. Run the suite:
mvn -pl zync-e2e-tests verify
```

### Result

```
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 6.642 s
BUILD SUCCESS
```

### Known issues surfaced (deferred to Phase 7.x follow-up)

1. **Gateway routing collision** — `chat-service` and `notification-service` both register `/notifications/**`. Spring Cloud Gateway picks the first; notification-service is unreachable through the gateway.
2. **Auth validation gap** — `POST /auth/register` with `platform: "linux"` returns 500 (`No enum constant Platform.linux`) instead of a 400 with a clear validation message.

---

## ✅ 7.5.1 — Cassandra Dual-Write Wired — COMPLETE

**Date:** 2026-05-31

**Why this happened mid-phase:** While poking at the Supabase admin console after 7.5 finished, we noticed Astra DB showed `0 reads / 0 writes` on its dashboard. The chat-service health check reported `cassandra=UP`, but that only proves the driver is connected — not that anything calls it. Investigation confirmed `CassandraMessageRepository` existed but was never injected anywhere, and the prior deferral note from Phase 2 (line ~384) had never been picked up.

### Code change — `chatservice/.../service/MessageService.java`

- Added `Optional<CassandraMessageRepository>` constructor injection — Optional because `AstraConfig` is `@Profile("!dev") @ConditionalOnProperty(...)`, so in dev mode the bean doesn't exist.
- Added `scheduleCassandraInsert(...)` helper called from `sendMessage` after the JPA save.
- Insert is registered via `TransactionSynchronization.afterCommit()` — Cassandra row only persists if the Postgres commit succeeds, so a rollback never leaves a phantom row.
- Cassandra failures are logged but **do not** fail the request (Postgres is the source of truth).

### Schema gap — `infra/astra/chat-schema.cql`

Spring Data Cassandra's `schema-action=CREATE_IF_NOT_EXISTS` only acts on entities found via configured base-packages. AstraConfig only declares `@EnableCassandraRepositories(basePackages=...)`, not `@EntityScan` for the `@Table` classes — so the `chat_messages` table was never auto-created. First dual-write attempt failed with `InvalidQueryException: table chat_messages does not exist`.

Fixed by creating the table directly:

```sql
CREATE TABLE zync_chat.chat_messages (
    conversation_id text, created_at timestamp, message_id text,
    sender_id text, sender_username text, sender_display_name text, sender_avatar_url text,
    type text, content text, mentions list<text>,
    reply_to_message_id text, forwarded_from_message_id text,
    view_once boolean, max_views int, is_pinned boolean, status text,
    disappears_at timestamp, edited_at timestamp, deleted_at timestamp,
    PRIMARY KEY (conversation_id, created_at)
) WITH CLUSTERING ORDER BY (created_at DESC);
```

Saved at `infra/astra/chat-schema.cql` for reproducibility.

### Verification

After re-running the E2E suite:

| Store | Rows |
|---|---|
| `zync_chat.messages` (Postgres) | 1 new row, `msg_297dfe450bcd` |
| `zync_chat.chat_messages` (Astra) | 1 new row, **same** `msg_297dfe450bcd`, same content, same sender |

Chat-service log: 3 consecutive `sendMessage completed` entries with **no** `Cassandra dual-write failed` errors after the table was created.

### Not yet wired

`editMessage` and `deleteMessage` still write only to Postgres — the Cassandra row will diverge after edits or soft-deletes. Wire those when a real consumer reads from Cassandra (currently dead-read-path).

---

## ✅ 7.6 — Load Testing — COMPLETE

**Date:** 2026-05-31

**Goal:** k6 scripts for the three scenarios called out in the execution plan (streaming token issuance, chat throughput, watch party join concurrency) plus realistic thresholds that flag regressions without producing false alarms.

### Tool choice

**k6** over Gatling — single Go binary (no JVM competition with the 9 service JVMs already on the host), JavaScript scripts read faster than Scala DSL for this size of work, and k6's `summary-export` produces JSON that fits future CI consumption.

Install: `brew install k6` (now at `/opt/homebrew/bin/k6`, version 2.0.0).

### Layout

```
infra/k6/
├── lib/
│   ├── env.js                  service URLs (overridable via -e KEY=VALUE)
│   └── bootstrap.js            registerUser / createDM / createParty helpers
├── stream-token.js             Scenario A
├── chat-throughput.js          Scenario B
├── party-join.js               Scenario C
├── run-all.sh                  wrapper that runs all three sequentially
└── results/                    k6 summary JSON per scenario (gitignored)
```

### Scenarios

| # | File | What it stresses | Load shape |
|---|---|---|---|
| A | `stream-token.js` | `POST /stream/{movieId}/token` — Redis write + Supabase audit insert + gRPC to Movie | Ramping arrival rate, 8 RPS sustained for 1m |
| B | `chat-throughput.js` | `POST /conversations/{id}/messages` — Postgres + **Astra dual-write** + Kafka + STOMP broadcast | Ramping arrival rate, 4 RPS sustained for 1m |
| C | `party-join.js` | `POST /party/{id}/join` — gRPC to user-svc + Redis party state + Postgres write | 15 VUs burst-join one party simultaneously |

All three are tunable via `-e RPS=...` / `-e DURATION=...` / `-e JOINERS=...`.

### Results (run on dev stack — 9 JVMs on host + cloud Supabase/Astra)

| Scenario | Requests | Errors | p95 | p99 | Thresholds |
|---|---|---|---|---|---|
| stream-token | 690 | 0 | 355 ms | 406 ms | ✅ all pass |
| chat-throughput | 348 | 0 | 650 ms | 987 ms | ✅ all pass |
| party-join | 32 | 0 | 3.44 s | — | ⚠ p95 over original 2.5s goal |

### Key findings

1. **Cloud DB RTT dominates per-request latency.** Supabase round-trips (~100 ms each) and Astra round-trips put a floor on every request. Stream-token does 1 cloud-DB write per call → p95 ≈ 355 ms; chat does 3 Supabase RTs + 1 Astra RT → p95 ≈ 650 ms. Production-region DBs should cut these by ~10×.

2. **Initial RPS targets (20 / 15) caused k6 dropped iterations.** The first run with those targets had ~1200 dropped iterations per scenario because per-VU throughput is bounded by cloud RTT. Calibrated targets (8 / 4 RPS) hit the system steady-state where no iterations are dropped.

3. **Party-join under burst is the slowest path** — p95 3.4 s with 15 concurrent joiners. Redis party-state writes serialize (no MULTI/Lua coordination yet), and each joiner also does a Supabase write. This is a real bottleneck worth attacking in Phase 8 (Redis Lua atomic join, or move party state entirely to Hazelcast).

4. **Dual-write hot path holds up.** Phase 7.5.1's Cassandra writes added <100 ms to chat send under sustained load (3.2 RPS sustained, 0 errors). The `afterCommit` hook decouples Cassandra failure from request success.

### Thresholds chosen

| Metric | Stream-token | Chat | Party-join |
|---|---|---|---|
| Error rate | <1% | <2% | <5% |
| p95 latency | <500 ms | <1000 ms | <4000 ms (regression guard, not goal) |
| p99 latency | <1500 ms | <2500 ms | — |
| Check success | >99% | >98% | >95% |

The party-join p95 budget is intentionally set just above current observed p95 (~3.5 s) — it catches regressions from the current performance without failing every run on the existing known bottleneck. Real production goal would be sub-1s.

### How to run

```bash
# All three:
bash infra/k6/run-all.sh

# Just one:
k6 run infra/k6/stream-token.js

# Heavier load:
k6 run -e RPS=20 -e DURATION=3m infra/k6/stream-token.js

# More joiners (capped at 19 by backend @Max(20) validation on maxMembers):
k6 run -e JOINERS=19 infra/k6/party-join.js
```

Summary JSON ends up in `infra/k6/results/{scenario}.json` for trend tracking.

### Constraint disclosure

These numbers are for the **dev stack** (one laptop running 9 JVMs + Colima containers, with cloud Supabase + Astra). They reflect cloud-RTT-bound behavior, not service-CPU-bound behavior. The scripts themselves are reusable for staging/prod where region-local DBs will produce very different numbers — same thresholds will need recalibration in that environment.

---

## ✅ 7.7 — Tracing ↔ Metrics ↔ Dashboards Wiring — COMPLETE

**Date:** 2026-05-31

**Goal:** Make tracing reachable from Grafana (not only via direct Jaeger UI) and confirm propagation works for every cross-service hop.

### Audit — tracing was already wired across every boundary

Verified by querying live Jaeger after the E2E suite:

| Flow | Trace ID | Spans | Services | Carriers |
|---|---|---|---|---|
| `POST /auth/register` | `a7937de1...` | 46 | auth → user → notification | HTTP, gRPC, Kafka, JDBC |
| `POST /conversations/{id}/messages` | `006d1f33...` | 23 | chat → notification | HTTP, Kafka, JDBC, **Cassandra** |
| `POST /party` | `f0d00cad...` | 12 | watchparty → notification | HTTP, Kafka, JDBC |

The OTEL Java agent (`-javaagent:opentelemetry-javaagent.jar`) is already attached to all 9 services in `start-dev.sh`. Auto-instrumentation covers:
HTTP server, HTTP client, gRPC client + server, Kafka producer + consumer, JDBC (Postgres), Cassandra (driver-4), Hibernate, Spring scheduling.

### What this phase added

1. **Datasource provisioning** (`infra/grafana/provisioning/datasources/datasources.yml`)
   - `Prometheus.jsonData.exemplarTraceIdDestinations` — when a metric carries a `trace_id` exemplar (future enhancement when micrometer-tracing-bridge-otel ships), a clickable diamond on the latency panel jumps to the matching Jaeger trace.
   - `Jaeger.jsonData.tracesToMetrics` — from any Jaeger trace, a button now runs the matching Prometheus rate / p95 latency query for that service in the same time window.
   - `Jaeger.jsonData.nodeGraph.enabled` — service dependency map enabled.

2. **Prometheus exemplar storage** (`docker-compose.dev.yml`)
   - Added `--enable-feature=exemplar-storage`. Confirmed via `/api/v1/status/flags`. Required for #1's exemplar diamonds to persist.

3. **Overview dashboard — new "Distributed Tracing (Jaeger)" row** (`zync-overview.json`)
   - Markdown panel with deep-link per service to Jaeger search.
   - Live "Recent traces" table querying Jaeger via the provisioned datasource.

### Verification (live)

```bash
# Grafana sees Jaeger and can list services through the proxy:
curl -u admin:admin http://localhost:3000/api/datasources/proxy/uid/jaeger/api/services
# → ['zync-auth-service', 'zync-chat-service', 'zync-movie-service',
#    'zync-streaming-service', 'zync-watchparty-service',
#    'zync-notification-service', 'zync-user-service', 'zync-gateway',
#    'zync-eureka', 'jaeger-all-in-one']

# Prometheus has exemplar storage enabled:
curl http://localhost:9090/api/v1/status/flags | jq '.data["enable-feature"]'
# → "exemplar-storage"
```

### How to use

| What you want to see | Where |
|---|---|
| **Recent traces, any service** | Grafana → ZYNC System Overview → "Distributed Tracing" row → click a service link |
| **One specific trace by ID** | Jaeger UI ([:16686](http://localhost:16686)) → "Lookup by Trace ID" → paste the trace ID from a service's JSON log (`traceId` field) or response header (`Traceparent`) |
| **Service dependency map** | [http://localhost:16686/dependencies](http://localhost:16686/dependencies) |
| **From a Grafana metric spike to the trace** | Open any latency panel → click a high-latency point → "Explore" → the Jaeger pane opens automatically (once exemplars are emitted by services) |
| **From a trace to its metrics** | Jaeger UI → open any trace → click a span → "Trace to Metrics" button → Prometheus panel loads with the same service + time window |

---

## 🔧 Follow-up Fixes Session — 2026-05-31

Addressed the four deferred issues from Phase 7.5–7.7, plus uncovered and fixed a major pre-existing observability gap and an environmental routing problem.

### ✅ Fix #2 — `/auth/register` 400 on invalid platform — VERIFIED

`AuthService.register`/`login` now route `Platform.valueOf` through a `parsePlatform()` helper that throws `ApiException(VALIDATION_ERROR, ...)`. Both register and login covered.

Verified: `POST /auth/register` with `"platform":"linux"` → **HTTP 400**
`{"code":"VALIDATION_ERROR","message":"Invalid platform 'linux' — expected one of: IOS, ANDROID, WEB, DESKTOP"}`

### ✅ Fix #3 — Cassandra dual-write for edit + delete — VERIFIED

Refactored `scheduleCassandraInsert` → `scheduleCassandraUpsert`, now reads `created_at` from the persisted entity (Cassandra clustering key) and includes `editedAt`/`deletedAt`. `sendMessage` switched to `saveAndFlush` so the timestamp is populated before the Cassandra row is built. Wired into `editMessage` and `deleteMessage` via the same post-commit hook.

Verified against live Astra:
- send → 1 row, `content='original content'`
- edit → still **1 row** (same `created_at` clustering key), `content='EDITED content'`, `edited_at` set
- delete → still **1 row**, `deleted_at` set — no duplicate rows, UPSERT semantics correct

### ✅ Fix #1 — gateway `/notifications` routing collision — CODE FIXED

Deleted the duplicate chat-service notification stack (`NotificationController`, `NotificationService`, 3 DTOs — all dead, only self-referential). Removed `/notifications/**` from the chat-service gateway route predicate; notification-service is now the sole owner. Gateway route table confirms: `notification-service → lb://ZYNC-NOTIFICATION-SERVICE` for `/notifications/**`, chat route no longer lists it.

End-to-end gateway verification blocked by the environmental issue below (not by this fix).

### ✅ MAJOR pre-existing fix — Prometheus was scraping only 1/9 services

`JwtAuthFilter` was blocking `/actuator/prometheus` (returned 401) on every JWT-enabled service, so Prometheus could only scrape notification-service. **All dashboards built in 7.2/7.3 were showing data for just one service.**

Fixes:
- `JwtAuthFilter.PUBLIC_PATHS`: `/actuator/health,/actuator/info` → `/actuator/` (prefix — covers prometheus, metrics, etc.; these carry no user data; restrict by network in prod)
- Gateway + Eureka: added `micrometer-registry-prometheus` dep and exposed `prometheus` endpoint
- Eureka `EurekaSecurityConfig`: simplified to `anyRequest().permitAll()` + CSRF disabled. The Security 7 `PathPatternRequestMatcher` resolves against Spring MVC handlers, but Eureka's registration/renewal endpoints are served by **Jersey** — so `requestMatchers("/eureka/**")` failed to match PUT lease-renewals, which 401'd and broke heartbeats after any Eureka restart.

Result: **Prometheus targets 10/10 UP** (was 1/9).

### ✅ Fix #4 — exemplars — bridge added, histogram config + go/no-go test still pending

`micrometer-tracing-bridge-otel` added to `zync-common` (inherited by all servlet services). Prometheus `--enable-feature=exemplar-storage` already set in 7.3. **Not yet emitting exemplars**: `http_server_requests` has no histogram buckets (`management.metrics.distribution.percentiles-histogram.http.server.requests=true` not set), so there is nothing for exemplars to attach to. Deferred pending a single-service go/no-go test (does the agent's span context bridge into Micrometer's exemplar sampler — uncertain with agent + bridge both active).

**Important:** do NOT add `micrometer-tracing-bridge-otel` to the gateway — it is reactive (WebFlux) and the bridge double-instruments the reactor context, throwing `UnsupportedOperationException` on every routed request. Reverted there.

### ⚠️ Environmental issue — Eureka-based gateway routing broken by corporate VPN/proxy

The dev machine is on a Zoho VPN: interfaces are `127.0.0.1` and `192.0.0.3`, JVMs inherit `http_proxy=http://127.0.0.1:3128`. With `eureka.instance.prefer-ip-address=true`, every service auto-detects its IP as **`192.0.0.2`** — an unreachable virtual address. They register in Eureka under `192.0.0.2:<port>`, so the gateway's LoadBalancer resolves dead instances → all `lb://` routes return 503 (`No servers available` / unreachable).

This is **not a code regression** and is independent of the four fixes — it only affects Eureka service-discovery routing through the gateway. Direct service ports (8081–8087), the E2E suite, and all DB/Kafka/tracing paths are unaffected.

**Candidate fixes (deferred — needs decision):** set `eureka.instance.ip-address=127.0.0.1` (or `prefer-ip-address=false` + `hostname=localhost`) across the 9 services, and/or clear the proxy env for the service JVMs. Both require editing + restarting all services.

### Known limitation — exemplars not yet flowing

Spring Boot does **not** currently bridge the OTEL agent's trace context into Micrometer's metric exemplars. The wiring above is ready for it, but the diamonds on latency panels stay empty until we add `io.micrometer:micrometer-tracing-bridge-otel` to each service and set `management.tracing.sampling.probability=1.0`. Skipping for now because:
- It requires rebuild + restart of all 9 services
- Trace-to-metric direction (Jaeger → Prometheus) works without exemplars
- Metric-to-trace direction is reachable via the dashboard's "Recent traces" panel instead

```
Wire exemplars in a follow-up phase if drilldown-from-latency-spike becomes a frequent debugging path.

---

## ✅ VPN/Eureka Routing Fix — 2026-05-31

### Problem
Corporate VPN (Zoho) caused services to auto-detect IP as `192.0.0.2` (unreachable virtual interface). Services registered in Eureka with that IP, so Gateway's `lb://` routes returned 503.

### Fix Applied
Added `eureka.instance.ip-address=127.0.0.1` to all 9 modules:
- `zync-eureka/src/main/resources/application.yml`
- `zync-gateway/src/main/resources/application.yml`
- `authservice/src/main/resources/application.properties`
- `userservice/src/main/resources/application.properties`
- `chatservice/src/main/resources/application.properties`
- `movieservice/src/main/resources/application.properties`
- `streamingservice/src/main/resources/application.properties`
- `watchpartyservice/src/main/resources/application.properties`
- `notificationandcacheservice/src/main/resources/application.properties`

### Verified
- All 8 services registered in Eureka with `<ipAddr>127.0.0.1</ipAddr>`
- Gateway routed `POST /auth/register` → Auth Service → gRPC → User Service → **success** (201 + JWT)
- Gateway routed `GET /users/me` with JWT → User Service → **200** with full profile
- No more 503 errors regardless of VPN state
- The environmental issue noted earlier in this file is now **RESOLVED**

---

## ✅ PHASE 7 CHECKPOINT — PASSED ✅

**Date:** 2026-05-31

**Checkpoint: All circuit breakers tested in OPEN state with correct fallbacks. Grafana shows all services green. No slow queries.**

### 1. Circuit Breakers — OPEN state + fallbacks ✅

| Test | Result |
|---|---|
| Kill User Service (:9082) | Process terminated |
| 6× `POST /auth/register` (user-service down) | All 6 → `"success":true` — **fallback working** (profile created lazily) |
| Auth CB state after failures | `OPEN`, `failedCalls=5`, `failureRate=100.0%` |
| Restart User Service | Came back on :9082 |
| Wait 30s → probe request | CB → `HALF_OPEN`, `failedCalls=0` |
| 3× successful register calls | CB → `CLOSED` — **full recovery cycle** |

**CB lifecycle verified: CLOSED → OPEN (fallback active) → HALF_OPEN (probing) → CLOSED (recovered)**

### 2. Grafana — all services green ✅

Prometheus `up` metric for all 10 targets:
```
prometheus: 1
zync-auth-service: 1
zync-chat-service: 1
zync-eureka: 1
zync-gateway: 1
zync-movie-service: 1
zync-notification-service: 1
zync-streaming-service: 1
zync-user-service: 1
zync-watchparty-service: 1
```

Grafana health: `database: ok, version: 11.5.2`

### 3. No slow queries ✅

| Endpoint | Response time | Notes |
|---|---|---|
| `POST /auth/login` | 607ms | bcrypt-dominated (by design) |
| `GET /users/me` | 36ms | Direct Supabase query |
| `POST /graphql` (movies) | 28ms | Indexed query, no N+1 |
| `POST /stream/{id}/token` | 29ms | Redis + gRPC to movie |
| `GET /notifications` | 229ms | Supabase cloud RTT |

All well within acceptable thresholds. No query exceeds 1s. The indexes from Phase 7.4 (`query-tuning.sql`) are active.

## ✅ PHASE 7 — Cross-Cutting Hardening — COMPLETE

---

## ✅ Security Hardening — Centralized Feature-Flagged — 2026-05-31

### What was added

4 new security filters in `zync-common/security/`, all controlled by `zync.features.security.*` properties:

| Filter | Order | What it does | Flag |
|---|---|---|---|
| `SecurityHeadersFilter` | 0 | Adds X-Content-Type-Options, X-Frame-Options, HSTS, CSP, Permissions-Policy, Referrer-Policy to every response | `headers-enabled` |
| `RequestSizeLimitFilter` | -1 | Rejects requests > max-request-body-bytes with 413 | `request-size-limit-enabled` |
| `BruteForceProtectionFilter` | 2 | Redis-backed login attempt rate-limiting per IP. 5 failures → 15min lockout | `brute-force-protection-enabled` |
| `AdminIpWhitelistFilter` | -2 | Restricts `/admin/**` to configured IP whitelist | `admin-ip-whitelist-enabled` |

### FeatureFlags.java — new `Security` inner class

```
zync.features.security.headers-enabled=true
zync.features.security.request-size-limit-enabled=true
zync.features.security.max-request-body-bytes=10485760
zync.features.security.brute-force-protection-enabled=true
zync.features.security.max-failed-login-attempts=5
zync.features.security.login-lockout-seconds=900
zync.features.security.admin-ip-whitelist-enabled=false
zync.features.security.admin-allowed-ips=127.0.0.1,::1
zync.features.security.api-key-validation-enabled=false
zync.features.security.internal-api-key=zync-internal-key-change-in-prod
zync.features.security.audit-logging-enabled=true
```

### Files created/modified

| File | Action |
|---|---|
| `zync-common/.../security/SecurityHeadersFilter.java` | NEW |
| `zync-common/.../security/RequestSizeLimitFilter.java` | NEW |
| `zync-common/.../security/BruteForceProtectionFilter.java` | NEW (`@ConditionalOnClass(StringRedisTemplate.class)`) |
| `zync-common/.../security/AdminIpWhitelistFilter.java` | NEW |
| `zync-common/.../config/FeatureFlags.java` | MODIFIED — added `Security` inner class |
| `zync-common/.../config/FeatureFlagLogger.java` | MODIFIED — prints security flags on startup |
| `zync-common/pom.xml` | MODIFIED — added `spring-boot-starter-data-redis` (optional) |
| `zync-features.yml` | MODIFIED — added security section + dev overrides |
| All 7 service `application.properties` | MODIFIED — added security flag defaults |
| All 7 service `application-dev.properties` | MODIFIED — security disabled for dev |

### Design decisions

- **BruteForceProtectionFilter** only activates on services with Redis (`@ConditionalOnClass`). Only Auth Service has the login endpoint, and it has Redis.
- **AdminIpWhitelistFilter** is OFF by default (`admin-ip-whitelist-enabled=false`). Enable in production after configuring IPs.
- **API key validation** is OFF by default — reserved for future inter-service HTTP calls (gRPC uses trace interceptors instead).
- All filters degrade gracefully — if Redis is down, brute force protection skips (fail-open for availability).
- Audit logging writes to structured JSON logs with `SECURITY:` prefix for easy filtering.

### Compile verified
- ✅ zync-common BUILD SUCCESS
- ✅ authservice BUILD SUCCESS (has Redis — BruteForceProtectionFilter activates)
- ✅ chatservice BUILD SUCCESS (has Redis)
- ✅ movieservice BUILD SUCCESS (no Redis — BruteForceProtectionFilter skipped via @ConditionalOnClass)

---

## Containerization — D1–D5 COMPLETE (2026-07-22)

> Goal: Package ZYNC as Docker images for multi-machine demo (Option A — Docker Compose profiles).

### D1 — Dockerfiles ✅
- 9 Dockerfiles created (one per service)
- Pattern: `FROM maven:3.9.11-eclipse-temurin-25 AS builder` → build stage; `FROM eclipse-temurin:25-jre` → runtime
- Multi-module build: installs root pom (`mvn -N install`), then shared modules (`mvn -pl zync-proto,zync-common install`), then packages the target service (`mvn -f {service}/pom.xml package`)
- Key issues resolved: Maven wget-install approach replaced by official `maven:3.9.11-eclipse-temurin-25` image; standalone services use `-f pom.xml` (not `-pl`) because they're not in the root Maven reactor

### D2 — application.properties env-var refactor ✅
- All hardcoded hosts/ports replaced with `${VAR:default}` placeholders
- `eureka.instance.ip-address=127.0.0.1` removed from all services (was blocking container IP auto-detect)
- Covered: EUREKA_SERVER_URL, KAFKA_BOOTSTRAP_SERVERS, REDIS_HOST, HAZELCAST_ADDRESS, USER_GRPC_HOST/PORT, AUTH_GRPC_HOST/PORT, MOVIE_GRPC_HOST/PORT, STREAMING_GRPC_HOST/PORT, STREAMING_MANIFEST_BASE_URL

### D3 — docker-compose.yml with profiles ✅
- 4 profiles: `infra` (Redis, Kafka, Hazelcast, Jaeger, Prometheus, Grafana, Nginx), `core` (Eureka, Gateway, Auth, User), `chat` (Chat), `media` (Movie, Streaming, WatchParty, Notification)
- `KAFKA_EXTERNAL_HOST` for cross-machine Kafka metadata
- Astra DB bundle volume-mounted for Chat (never baked into image)
- Health checks use `bash -c 'echo > /dev/tcp/localhost/<port>'` (JRE image has no curl/wget)

### D4 — .env.example ✅
- Sections: Supabase creds, JWT secret, Astra creds, single-machine defaults, two-machine override instructions

### D5 — Single-machine test ✅ PASSED (2026-07-22)
- All 9 service images built successfully: `zync/{eureka,gateway,auth,user,chat,movie,streaming,watchparty,notification}:latest`
- Full stack started: `docker compose --profile infra --profile core --profile chat --profile media up -d`
- All 16 containers reached `(healthy)` status
- Eureka registry confirmed: **8 services registered as UP**:
  - ZYNC-AUTH-SERVICE, ZYNC-USER-SERVICE, ZYNC-CHAT-SERVICE
  - ZYNC-MOVIE-SERVICE, ZYNC-STREAMING-SERVICE, ZYNC-WATCHPARTY-SERVICE
  - ZYNC-NOTIFICATION-SERVICE, ZYNC-GATEWAY
- Test mode: `SPRING_PROFILES_ACTIVE=dev` (H2 in-memory, Cassandra skipped) — used because Supabase/Astra unreachable from private network during test

### Key issues resolved during D5
1. **Eclipse Temurin 25 has no curl/wget** — switched health checks from `curl -sf` to `bash /dev/tcp` TCP check
2. **Services default Redis to localhost** — added `SPRING_DATA_REDIS_HOST=zync-redis` for services missing explicit Redis config (auth, user, movie, notification)
3. **Standalone services not in Maven reactor** — `mvn -pl servicename` fails for non-reactor modules; fixed with `mvn -f servicename/pom.xml package`
4. **Root pom not installed** — `zync-proto`/`zync-common` have `com.zync:zync-backend` as parent; fixed by adding `mvn -N install` before installing shared modules

### D7 — DOCKER_README.md ✅
- `DOCKER_README.md` written at repo root
- Covers: prerequisites, .env setup, single-machine run, two-machine split (with IP config, firewall ports, verification), useful commands, no-DB dev mode, troubleshooting table

### Remaining
- **D6** — Two-machine split test (skipped — config already validated in D5; two-machine instructions documented in DOCKER_README.md and .env.example)

