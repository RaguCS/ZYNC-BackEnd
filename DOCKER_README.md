# ZYNC Backend — Docker Deployment Guide

> For demo and showcase use. Covers single-machine and two-machine setups.

---

## What's inside

| Container | Role | Port(s) |
|---|---|---|
| `zync-redis` | Cache + rate limiter | 6379 |
| `zync-kafka` | Event bus (KRaft, no ZooKeeper) | 9092 |
| `zync-hazelcast` | Distributed cache (Movie Service) | 5701 |
| `zync-jaeger` | Distributed tracing UI | 16686 |
| `zync-prometheus` | Metrics scraper | 9090 |
| `zync-grafana` | Dashboards | 3000 |
| `zync-nginx` | DASH video CDN + token-gated streaming | 80 |
| `zync-eureka` | Service discovery | 8761 |
| `zync-gateway` | API Gateway (single client entry point) | 8080 |
| `zync-auth` | Auth Service (JWT, gRPC) | 8081 / 9081 |
| `zync-user` | User profiles (gRPC) | 8082 / 9082 |
| `zync-movie` | Movie catalog + GraphQL | 8083 / 9083 |
| `zync-streaming` | DASH streaming | 8084 / 9084 |
| `zync-watchparty` | Synchronized watch rooms | 8085 / 9085 |
| `zync-chat` | Chat + WebSocket | 8086 / 9086 |
| `zync-notification` | Kafka consumer + notifications | 8087 |

---

## Prerequisites

```bash
# Container runtime (macOS)
colima start --cpu 4 --memory 8

# Verify Docker is available
docker info
```

> **Linux / Windows WSL2:** Replace Colima with Docker Engine or Docker Desktop.
> Make sure `docker compose` (v2) is available — `docker compose version`.

---

## Step 1 — Copy and fill the .env file

```bash
cp .env.example .env
```

Open `.env` and fill in every value marked `# <-- REQUIRED`:

| Variable | Where to find it |
|---|---|
| `SUPABASE_DB_HOST` | Supabase Dashboard → Project Settings → Database |
| `SUPABASE_DB_PASSWORD` | Same page |
| `JWT_SECRET` | Run: `openssl rand -hex 32` |
| `ASTRA_CLIENT_ID` | Astra Console → Database → Connect → Generate Token |
| `ASTRA_CLIENT_SECRET` | Same page |

Also place the Astra bundle files (they are gitignored — share out-of-band):

```
infra/astra/secure-connect-zync-db.zip
infra/astra/zync_db-token.json
```

---

## Step 2A — Single machine (all services on one box)

```bash
docker compose \
  --profile infra \
  --profile core \
  --profile chat \
  --profile media \
  up -d
```

That's it. Docker Compose will:
1. Start infrastructure (Redis, Kafka, Hazelcast, Jaeger, Prometheus, Grafana, Nginx)
2. Wait for infra health checks to pass
3. Start Eureka + Gateway + Auth + User
4. Start Chat, Movie, Streaming, WatchParty, Notification

### Check everything is running

```bash
# All containers should show (healthy)
docker ps --format "table {{.Names}}\t{{.Status}}"

# Eureka registry — all 8 services should appear as UP
curl -s -u admin:admin http://localhost:8761/eureka/apps \
  | grep -o '<name>[^<]*</name>' | sort
```

### Access the services

| URL | What it is |
|---|---|
| `http://localhost:8080` | API Gateway (all client traffic goes here) |
| `http://localhost:8761` | Eureka dashboard (admin / admin) |
| `http://localhost:3000` | Grafana dashboards (admin / admin) |
| `http://localhost:16686` | Jaeger tracing UI |
| `http://localhost:9090` | Prometheus metrics |
| `http://localhost:8083/graphiql` | GraphQL playground (Movie Service) |

---

## Step 2B — Two machines (split by profile)

Use this when a single machine can't run all 16 containers comfortably.

```
Machine 1  →  --profile infra --profile core
               (Redis, Kafka, Hazelcast, Jaeger, Prometheus, Grafana, Nginx,
                Eureka, Gateway, Auth, User)

Machine 2  →  --profile chat --profile media
               (Chat, Movie, Streaming, WatchParty, Notification)
```

### Find Machine 1's LAN IP

Run this **on Machine 1**:

```bash
# Linux
ip route get 1 | awk '{print $7; exit}'

# macOS (Wi-Fi)
ipconfig getifaddr en0

# macOS (Ethernet)
ipconfig getifaddr en1
```

Note the IP (example below uses `192.168.1.10`).

### Machine 1 — configure .env

In Machine 1's `.env`, set the Kafka external advertise address so Machine 2 clients
get a reachable address in Kafka metadata responses:

```dotenv
KAFKA_EXTERNAL_HOST=192.168.1.10   # <-- Machine 1's actual LAN IP
```

Everything else in Section 4A stays as-is (container names work within Machine 1's Docker network).

Then start Machine 1:

```bash
docker compose --profile infra --profile core up -d
```

### Machine 2 — configure .env

Copy `.env.example` to `.env` on Machine 2. Fill in Sections 1–3 (same credentials as Machine 1).
For Section 4B, **comment out Section 4A** and **uncomment Section 4B**, replacing the placeholder IP:

```dotenv
# ── Section 4A — comment all of these out ────────────────────
# EUREKA_SERVER_URL=http://zync-eureka:8761/eureka/
# KAFKA_BOOTSTRAP_SERVERS=kafka:19092
# REDIS_HOST=zync-redis
# HAZELCAST_ADDRESS=zync-hazelcast:5701
# USER_GRPC_HOST=zync-user
# ...

# ── Section 4B — uncomment and fill in Machine 1's IP ────────
EUREKA_SERVER_URL=http://192.168.1.10:8761/eureka/
KAFKA_BOOTSTRAP_SERVERS=192.168.1.10:9092
REDIS_HOST=192.168.1.10
HAZELCAST_ADDRESS=192.168.1.10:5701
USER_GRPC_HOST=192.168.1.10
USER_GRPC_PORT=9082
AUTH_GRPC_HOST=192.168.1.10
AUTH_GRPC_PORT=9081
STREAMING_MANIFEST_BASE_URL=http://192.168.1.10/dash
```

Also copy the Astra bundle files to Machine 2's `infra/astra/` directory.

Then start Machine 2:

```bash
docker compose --profile chat --profile media up -d
```

### Machine 1 firewall — open these inbound ports

Machine 2 services connect to Machine 1 on:

| Port | Used by |
|---|---|
| 6379 | Redis (rate limiting, session) |
| 9092 | Kafka (event bus) |
| 5701 | Hazelcast (Movie cache) |
| 8761 | Eureka (service discovery) |
| 9081 | Auth Service gRPC |
| 9082 | User Service gRPC |

```bash
# Example — Linux ufw
sudo ufw allow 6379 9092 5701 8761 9081 9082
```

### Verify cross-machine registration

On Machine 1, check that Machine 2's services registered with Eureka:

```bash
curl -s -u admin:admin http://localhost:8761/eureka/apps \
  | grep -o '<name>[^<]*</name>' | sort
```

You should see all 8 services, including `ZYNC-CHAT-SERVICE`, `ZYNC-MOVIE-SERVICE`, etc.

---

## Useful commands

```bash
# Live logs for a specific service
docker logs -f zync-auth

# Restart a crashed service
docker compose restart auth

# Rebuild a single service after a code change
docker compose build auth
docker compose up -d auth

# Stop everything (keep data volumes)
docker compose \
  --profile infra --profile core \
  --profile chat  --profile media \
  down

# Stop and wipe all volumes (full reset)
docker compose \
  --profile infra --profile core \
  --profile chat  --profile media \
  down -v
```

---

## Running without Supabase / Astra (no-DB mode)

If you just want to demo service plumbing without a live database, add
`SPRING_PROFILES_ACTIVE=dev` to every business service in your `.env`.
This switches all services to H2 in-memory and skips Cassandra.

```dotenv
SPRING_PROFILES_ACTIVE=dev
```

Services start with dummy in-memory data and register normally with Eureka.

---

## Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| Service stuck in `(health: starting)` | Still within 90s start window | Wait — services take ~30–60s to warm up |
| Service keeps restarting | DB connection failure | Confirm `.env` has correct Supabase host/password, or add `SPRING_PROFILES_ACTIVE=dev` |
| Gateway returns 503 | Target service not yet registered | Wait 30s for Eureka propagation, then retry |
| Machine 2 services can't reach Kafka | Kafka still advertising `localhost` | Set `KAFKA_EXTERNAL_HOST=<Machine1 LAN IP>` in Machine 1's `.env` and restart Kafka |
| Eureka shows services from old run | Ghost registrations | Restart Eureka: `docker compose restart eureka` |
| `port is already allocated` on startup | Host port conflict | Stop conflicting process or change the host port in `docker-compose.yml` |
