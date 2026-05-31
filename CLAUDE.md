# ZYNC Backend — Claude Context

> Read this file at the start of every session. It replaces the need to re-explain the project.
> Update `update.md` after completing each sub-phase.

---

## What is ZYNC?

Netflix-style socialized streaming platform. Users can watch movies, chat with friends, and host synchronized watch parties. Backend is a Java microservices system.

---

## Project Structure

```
ZYNC-BackEnd/
├── zync-proto/          Shared gRPC proto files (all services depend on this)
├── zync-common/         Shared DTOs, exceptions, tracing, JWT utils, feature flags
├── zync-eureka/         Service discovery (port 8761)
├── zync-gateway/        API Gateway — single entry point (port 8080)
├── authservice/         Auth (port 8081, gRPC 9081) ✅ Built
├── userservice/         User profiles (port 8082, gRPC 9082) ✅ Built
├── chatservice/         Chat + WebSocket (port 8086, gRPC 9086) ✅ Built
├── movieservice/        Movie catalog + GraphQL (port 8083, gRPC 9083) ✅ Built
├── streamingservice/    DASH streaming (port 8084, gRPC 9084) ✅ Built
├── watchpartyservice/   Sync watch parties (port 8085, gRPC 9085) ❌ Not started
├── notificationandcacheservice/ Kafka-consumer only (port 8087) ❌ Not started
├── docker-compose.dev.yml  Local infra containers
├── infra/               Kafka scripts, Prometheus config, Supabase SQL, Astra config
├── zync_backend_execution_plan.md  THE PLAN — follow this
├── update.md            Progress log — update after EVERY sub-phase
└── CLAUDE.md            This file
```

---

## Current Progress

| Phase | Status |
|---|---|
| Phase 1 — Infrastructure Foundation | ✅ COMPLETE |
| Phase 2 — Harden Auth + User + Chat | ✅ COMPLETE |
| Feature Flags (between P2 and P3) | ✅ COMPLETE |
| Phase 3 — Movie Service | 🔄 IN PROGRESS |
| Phase 3.1 — DB Schema + Scaffold | ✅ DONE |
| Phase 3.2 — JPA entities + repositories | ✅ DONE |
| Phase 3.3 — GraphQL schema + resolvers | ✅ DONE |
| Phase 3.4 — Admin REST endpoints | ✅ DONE |
| Phase 3.5 — gRPC server | ✅ DONE |
| Phase 3.6 — Hazelcast cache | ✅ DONE |
| Phase 3.7 — Kafka producer (MOVIE_ADDED) | ✅ DONE |
| Phase 3.8 — Eureka + Gateway routing | ✅ DONE |
| Phase 3 — Movie Service | ✅ COMPLETE |
| Phase 4 — Streaming Service | ✅ COMPLETE |
| Phase 5 — Watch Party Service | ✅ COMPLETE |
| Phase 6 — Notification Service | ❌ NEXT |
| Phase 7 | ❌ Not started |

**Always check `update.md` for the exact latest state before doing anything.**

---

## Working Agreement

1. Follow `zync_backend_execution_plan.md` strictly — phases and sub-phases in order.
2. Execute **one sub-phase at a time**.
3. After each sub-phase: update `update.md`, then **stop and ask the user** whether to continue.
4. Do not skip ahead, even if the next step seems obvious.
5. Each phase has a checkpoint — complete it before marking the phase done.

---

## Environment — CRITICAL

| Item | Detail |
|---|---|
| **PostgreSQL** | Supabase (cloud) — **NOT local Docker** |
| **Cassandra** | Astra DB by DataStax (cloud) — **NOT local Docker** |
| **Container Runtime** | Colima — NOT Docker Desktop |
| **Local containers** | Redis, Kafka (KRaft), Hazelcast, Jaeger, Prometheus, Grafana |
| **Java** | Spring Boot 4.x |
| **Build** | Maven multi-module |

### Supabase PostgreSQL

| Service | Schema | Connection suffix |
|---|---|---|
| Auth | `zync_auth` | `?sslmode=require&currentSchema=zync_auth` |
| User | `zync_user` | `?sslmode=require&currentSchema=zync_user` |
| Chat | `zync_chat` | `?sslmode=require&currentSchema=zync_chat` |
| Movie | `zync_movie` | `?sslmode=require&currentSchema=zync_movie` |

- Host: `db.YOUR_PROJECT_REF.supabase.co:5432/postgres`
- Schema init: `infra/supabase/init-schemas.sql` (run once in Supabase SQL Editor)
- Movie schema: `infra/supabase/movie-schema.sql` (run after init-schemas)
- `ddl-auto=update` — Hibernate manages table structure

### Astra DB (Cassandra)

- Bundle: `infra/astra/secure-connect-zync-db.zip` (gitignored)
- Token: `infra/astra/zync_db-token.json` (gitignored)
- Keyspace: `zync_chat` (Chat Service), `zync_party` (Watch Party — future)
- Active only in non-dev profile (`@Profile("!dev")`)

### Profiles

- **Default** → Supabase PostgreSQL, JWT enforced, full tracing
- **dev** → H2 in-memory, no JWT, no Cassandra, lenient resilience

---

## Service Port Map

| Service | HTTP | gRPC |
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

## Coding Style & Patterns

### Package Structure (per service)

```
com.zync.{servicename}/
  ├── controller/         REST controllers
  ├── service/            Business logic
  ├── repository/         JPA repos (+ cassandra/ subfolder if dual-db)
  ├── model/
  │   ├── entity/         JPA entities
  │   └── enums/          Java enums
  ├── dto/
  │   ├── request/        Inbound request DTOs
  │   ├── response/       Outbound response DTOs
  │   └── event/          Kafka event payloads
  ├── grpc/               gRPC server + client stubs
  ├── kafka/              Kafka producers/consumers
  ├── config/             Spring config classes
  └── {ServiceName}Application.java
```

### Main Application Class Pattern

```java
@SpringBootApplication
@EnableDiscoveryClient
@EnableAsync
@ComponentScan(
    basePackages = {"com.zync.{servicename}", "com.zync.common"},
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX,
        pattern = "com\\.zync\\.common\\.tracing\\.websocket\\..*"
    )
)
public class {Name}Application { ... }
```

### Shared Utilities (from `zync-common`)

- `ApiResponse<T>` — standard REST wrapper
- `PaginatedResponse<T>` — paginated list wrapper
- `ApiException` / `ErrorCode` / `GlobalExceptionHandler` — error handling
- `JwtAuthFilter` / `JwtUtil` — JWT validation
- `TracingFilter` / `TraceContext` / `@Traced` — distributed tracing
- `TraceClientInterceptor` / `TraceServerInterceptor` — gRPC trace propagation
- `KafkaTracePropagator` / `KafkaTraceExtractor` — Kafka trace headers
- `FeatureFlags` — all feature toggles via `@ConfigurationProperties`
- `CircuitBreakerEventLogger` — logs Resilience4j state transitions
- `ApiVersionInterceptor` / `GrpcServerConfig` — shared config beans

### Feature Flags Pattern

All services use `FeatureFlags.java` via `@ConfigurationProperties(prefix = "zync.features")`.
Flags are set in `application.properties` (prod defaults) and `application-dev.properties` (relaxed).
Never hardcode feature toggles — always go through the flags system.

### Rules

- No unnecessary comments — only add when WHY is non-obvious
- No speculative features — only implement what the sub-phase requires
- Use DTOs for everything, never expose JPA entities directly
- All Kafka publish calls are async (`@Async`) fire-and-forget
- All gRPC clients are protected with Resilience4j circuit breaker + retry + time limiter
- Redis keys follow namespace convention documented in `infra/REDIS_KEY_NAMESPACES.md`

---

## gRPC Communication Map (current)

```
Auth Service  ──gRPC──▶  User Service   (CreateUser during registration)
Chat Service  ──gRPC──▶  User Service   (GetUser, GetUsersByIds — lazy sync)
```

Coming:
```
Movie Service      ──gRPC──▶  (serves streaming)
Streaming Service  ──gRPC──▶  Movie Service   (GetDashManifest)
Watch Party        ──gRPC──▶  User Service + Streaming Service
```

---

## Kafka Topics

| Topic | Partitions | Retention | Publisher |
|---|---|---|---|
| `auth.events` | 3 | 30d | Auth Service |
| `user.events` | 3 | 30d | User Service |
| `chat.messages` | 6 | 7d | Chat Service |
| `chat.mentions` | 3 | 7d | Chat Service |
| `chat.typing` | 3 | 1min | Chat Service |
| `streaming.events` | 3 | 7d | Movie + Streaming Service |
| `party.events` | 3 | 7d | Watch Party Service |
| `notification.dlq` | 3 | 30d | Notification Service |
| `analytics.events` | 6 | 30d | (future) |

---

## Dev Tools

- **Start everything**: `./start-dev.sh` or `java --enable-preview --source 25 ZyncDevRunner.java`
- **Eureka dashboard**: http://localhost:8761 (admin/admin)
- **Grafana**: http://localhost:3000 (admin/admin)
- **Jaeger**: http://localhost:16686
- **Gateway**: http://localhost:8080

---

## Movie Service Schema (Phase 3.1 — already in Supabase)

Tables: `movies`, `categories`, `movie_categories`, `cast_members`, `movie_cast`, `movie_ratings`

File: `infra/supabase/movie-schema.sql`

**Run this in Supabase SQL Editor before Phase 3.2 starts.**
