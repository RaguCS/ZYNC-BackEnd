# ZYNC Backend — Deployment Plan

> This document covers three containerization strategies for distributing ZYNC's 9 microservices
> across multiple machines for demo and showcase purposes.
>
> **Selected approach:** Option A — Docker Compose with Profiles  
> **Reason:** Easiest to share, no extra tooling, Eureka handles cross-machine discovery.

---

## Architecture Context

Before choosing a strategy, understand what ZYNC's services depend on:

### Cloud services (never containerized)
| Service | Provider | Used by |
|---|---|---|
| PostgreSQL | Supabase (cloud) | Auth, User, Chat, Movie, Streaming, WatchParty |
| Cassandra | Astra DB by DataStax (cloud) | Chat, WatchParty |

### Local infrastructure (always containerized together)
| Container | Purpose | Port |
|---|---|---|
| Redis | Rate limiting, OTP, token cache, session | 6379 |
| Kafka | Event bus — 9 topics across all services | 9092 |
| Hazelcast | Movie metadata distributed cache | 5701 |
| Jaeger | Distributed tracing UI | 16686 |
| Prometheus | Metrics scraping | 9090 |
| Grafana | Metrics dashboards | 3000 |
| Nginx | DASH video CDN with token-gated auth_request | 80 |

### Spring Boot microservices
| Service | HTTP Port | gRPC Port | Profile group |
|---|---|---|---|
| Eureka (service discovery) | 8761 | — | `core` |
| Gateway (single entry point) | 8080 | — | `core` |
| Auth Service | 8081 | 9081 | `core` |
| User Service | 8082 | 9082 | `core` |
| Chat Service | 8086 | 9086 | `chat` |
| Movie Service | 8083 | 9083 | `media` |
| Streaming Service | 8084 | 9084 | `media` |
| Watch Party Service | 8085 | 9085 | `media` |
| Notification Service | 8087 | — | `media` |

### gRPC communication map
```
Auth        ──gRPC──▶  User         (CreateUser during registration)
Chat        ──gRPC──▶  User         (GetUser, GetUsersByIds — lazy sync)
Streaming   ──gRPC──▶  Movie        (GetDashManifest before issuing stream token)
WatchParty  ──gRPC──▶  User         (GetUser)
WatchParty  ──gRPC──▶  Streaming    (IssuePartyToken, GetMovieManifest)
Nginx       ──REST──▶  Streaming    (/stream/validate — auth_request per segment)
```

---

## Option A — Docker Compose with Profiles (Selected)

### How it works

Docker Compose profiles let you label each service with a tag. When you start Compose, you pass
`--profile <name>` and only services with that label start. One `docker-compose.yml` file covers
the entire cluster; each machine runs only the services assigned to it.

**Cross-machine discovery via Eureka:**
- Eureka runs on Machine 1
- Every service on every machine sets `EUREKA_SERVER_URL=http://<machine1-ip>:8761/eureka`
- When a service starts, it registers itself with its own IP and port in Eureka
- When Gateway needs to route to Movie Service (on Machine 2), it asks Eureka for the address
- Eureka returns the actual IP of the Movie Service container — Gateway connects directly

This means no static IP wiring between services. Add a third machine and just point its services
at the same Eureka.

### Machine split for demo/showcase

**Machine 1 — Control plane + infra**
```
Profiles: infra + core
Services: Redis, Kafka, Hazelcast, Jaeger, Prometheus, Grafana, Nginx,
          Eureka, Gateway, Auth, User
RAM requirement: ~6 GB
```

**Machine 2 — Media services**
```
Profiles: chat + media
Services: Chat, Movie, Streaming, WatchParty, Notification
RAM requirement: ~5 GB
```

Or if one machine is powerful enough:
```
Profiles: infra + core + chat + media   (everything)
```

### Dockerfile design — multi-stage build

Each service gets its own `Dockerfile`. All follow the same two-stage pattern:

**Stage 1 — Build**  
Uses a full JDK 25 image. Copies the entire repo root (so Maven can resolve `zync-proto` and
`zync-common` as local dependencies). Installs shared modules first, then builds only the target
service's JAR.

**Stage 2 — Runtime**  
Uses a JRE-only image (smaller). Copies only the fat JAR from Stage 1. Runs the service with
`--enable-preview` (required for Java 25 virtual threads).

```dockerfile
# Example: authservice/Dockerfile

# ── Stage 1: Build ───────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /workspace

# Copy shared modules first (cached layer — only rebuilds if pom/src changes)
COPY zync-proto/   zync-proto/
COPY zync-common/  zync-common/
COPY pom.xml       pom.xml

# Install shared modules into local Maven repo
RUN mvn -pl zync-proto,zync-common install -DskipTests -q

# Copy service source + build
COPY authservice/  authservice/
RUN mvn -pl authservice package -DskipTests -q

# ── Stage 2: Runtime ─────────────────────────────────────────
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=builder /workspace/authservice/target/*.jar app.jar
ENTRYPOINT ["java", "--enable-preview", "-jar", "app.jar"]
```

Every service's Dockerfile is identical except for the `authservice/` directory name.

### docker-compose.yml structure

```yaml
# docker-compose.yml  (replaces docker-compose.dev.yml for containerized runs)

services:

  # ── PROFILE: infra ──────────────────────────────────────────
  redis:
    profiles: ["infra"]
    image: redis:7-alpine
    container_name: zync-redis
    ports: ["6379:6379"]
    # ... same as docker-compose.dev.yml

  kafka:
    profiles: ["infra"]
    # ...

  hazelcast:
    profiles: ["infra"]
    # ...

  jaeger:
    profiles: ["infra"]
    # ...

  prometheus:
    profiles: ["infra"]
    # ...

  grafana:
    profiles: ["infra"]
    # ...

  nginx:
    profiles: ["infra"]
    # ...

  # ── PROFILE: core ───────────────────────────────────────────
  eureka:
    profiles: ["core"]
    build:
      context: .
      dockerfile: zync-eureka/Dockerfile
    container_name: zync-eureka
    ports: ["8761:8761"]
    environment:
      - SPRING_PROFILES_ACTIVE=default

  gateway:
    profiles: ["core"]
    build:
      context: .
      dockerfile: zync-gateway/Dockerfile
    container_name: zync-gateway
    ports: ["8080:8080"]
    environment:
      - EUREKA_SERVER_URL=${EUREKA_SERVER_URL}
      - JWT_SECRET=${JWT_SECRET}
    depends_on:
      eureka:
        condition: service_healthy

  auth:
    profiles: ["core"]
    build:
      context: .
      dockerfile: authservice/Dockerfile
    container_name: zync-auth
    ports:
      - "8081:8081"   # HTTP
      - "9081:9081"   # gRPC
    environment:
      - EUREKA_SERVER_URL=${EUREKA_SERVER_URL}
      - SPRING_DATASOURCE_URL=${AUTH_DB_URL}
      - SPRING_DATASOURCE_USERNAME=${DB_USERNAME}
      - SPRING_DATASOURCE_PASSWORD=${DB_PASSWORD}
      - JWT_SECRET=${JWT_SECRET}
      - SPRING_KAFKA_BOOTSTRAP_SERVERS=${KAFKA_BOOTSTRAP_SERVERS}

  user:
    profiles: ["core"]
    # similar to auth ...

  # ── PROFILE: chat ───────────────────────────────────────────
  chat:
    profiles: ["chat"]
    build:
      context: .
      dockerfile: chatservice/Dockerfile
    container_name: zync-chat
    ports:
      - "8086:8086"
      - "9086:9086"
    volumes:
      - ./infra/astra/secure-connect-zync-db.zip:/app/astra/secure-connect-zync-db.zip:ro
      - ./infra/astra/zync_db-token.json:/app/astra/zync_db-token.json:ro
    environment:
      - EUREKA_SERVER_URL=${EUREKA_SERVER_URL}
      - SPRING_DATASOURCE_URL=${CHAT_DB_URL}
      - ASTRA_BUNDLE_PATH=/app/astra/secure-connect-zync-db.zip
      - ASTRA_TOKEN=${ASTRA_TOKEN}
      - USER_GRPC_HOST=zync-user
      - USER_GRPC_PORT=9082

  # ── PROFILE: media ──────────────────────────────────────────
  movie:
    profiles: ["media"]
    container_name: zync-movie
    ports:
      - "8083:8083"
      - "9083:9083"
    # ...

  streaming:
    profiles: ["media"]
    container_name: zync-streaming
    ports:
      - "8084:8084"
      - "9084:9084"
    # ...

  watchparty:
    profiles: ["media"]
    container_name: zync-watchparty
    ports:
      - "8085:8085"
      - "9085:9085"
    volumes:
      - ./infra/astra/secure-connect-zync-db.zip:/app/astra/secure-connect-zync-db.zip:ro
      - ./infra/astra/zync_db-token.json:/app/astra/zync_db-token.json:ro
    # ...

  notification:
    profiles: ["media"]
    container_name: zync-notification
    ports: ["8087:8087"]
    # ...
```

### .env file structure

```env
# .env  (copy from .env.example — never commit this file)

# ── Eureka ─────────────────────────────────────────────────
# On Machine 1 (where Eureka runs):
EUREKA_SERVER_URL=http://localhost:8761/eureka
# On Machine 2 (replace with Machine 1's actual LAN IP):
# EUREKA_SERVER_URL=http://192.168.1.10:8761/eureka

# ── JWT ────────────────────────────────────────────────────
JWT_SECRET=your-256-bit-secret-here

# ── Supabase PostgreSQL ────────────────────────────────────
DB_HOST=db.YOUR_PROJECT_REF.supabase.co
DB_USERNAME=postgres
DB_PASSWORD=your-supabase-password
AUTH_DB_URL=jdbc:postgresql://${DB_HOST}:5432/postgres?sslmode=require&currentSchema=zync_auth
USER_DB_URL=jdbc:postgresql://${DB_HOST}:5432/postgres?sslmode=require&currentSchema=zync_user
CHAT_DB_URL=jdbc:postgresql://${DB_HOST}:5432/postgres?sslmode=require&currentSchema=zync_chat
MOVIE_DB_URL=jdbc:postgresql://${DB_HOST}:5432/postgres?sslmode=require&currentSchema=zync_movie
STREAMING_DB_URL=jdbc:postgresql://${DB_HOST}:5432/postgres?sslmode=require&currentSchema=zync_streaming

# ── Astra DB (Cassandra) ───────────────────────────────────
ASTRA_TOKEN=AstraCS:your-token-here
# Bundle is volume-mounted — no env var for path needed

# ── Kafka ──────────────────────────────────────────────────
# On Machine 1 (where Kafka runs):
KAFKA_BOOTSTRAP_SERVERS=zync-kafka:19092
# On Machine 2:
# KAFKA_BOOTSTRAP_SERVERS=192.168.1.10:9092

# ── Redis ──────────────────────────────────────────────────
REDIS_HOST=zync-redis
REDIS_PORT=6379
# On Machine 2:
# REDIS_HOST=192.168.1.10

# ── Hazelcast ──────────────────────────────────────────────
HAZELCAST_ADDRESS=zync-hazelcast:5701
# On Machine 2:
# HAZELCAST_ADDRESS=192.168.1.10:5701
```

### Startup commands

**Machine 1:**
```bash
# Start infrastructure + core services
docker compose --profile infra --profile core up -d

# Watch logs
docker compose --profile infra --profile core logs -f
```

**Machine 2:**
```bash
# Edit .env: set EUREKA_SERVER_URL, KAFKA_BOOTSTRAP_SERVERS, REDIS_HOST, HAZELCAST_ADDRESS
#            to Machine 1's LAN IP before running

# Start chat + media services
docker compose --profile chat --profile media up -d
```

**Single powerful machine (all services):**
```bash
docker compose --profile infra --profile core --profile chat --profile media up -d
```

**Rebuild a specific service after code change:**
```bash
docker compose build auth
docker compose --profile core up -d auth
```

### What someone needs to run this (demo handoff checklist)

```
[ ] Docker installed (or Colima on Mac: `colima start --cpu 4 --memory 6`)
[ ] Repo cloned
[ ] .env filled out (copy .env.example, add Supabase creds + JWT secret + Astra token)
[ ] infra/astra/secure-connect-zync-db.zip present (gitignored — must be shared separately)
[ ] infra/astra/zync_db-token.json present (gitignored — must be shared separately)
[ ] If running Machine 2: EUREKA_SERVER_URL in .env set to Machine 1's IP
```

### Pros and Cons

| Pro | Con |
|---|---|
| Single `docker-compose.yml` file — easy to understand | Machine 2 must be on same LAN or VPN for Eureka + Redis + Kafka access |
| No extra tooling beyond Docker | gRPC cross-machine calls require gRPC ports (90xx) open on firewall |
| `--profile all` runs everything on one machine | No automatic failover or load balancing |
| `.env` file drives all configuration | Build times are long (multi-stage Maven inside Docker) |

---

## Option B — Docker Swarm

### How it works

Docker Swarm turns multiple Docker hosts into a single logical cluster. Services are defined in a
`docker-stack.yml` (same format as Compose) and deployed across nodes. Docker creates an
**overlay network** that lets containers on different machines communicate as if they were local,
using service names as hostnames.

No changes to application properties needed — `zync-auth` on Node 2 can reach `zync-redis` on
Node 1 by name because the overlay network handles routing.

### Cluster setup

**On Machine 1 (becomes the Swarm manager):**
```bash
docker swarm init --advertise-addr <machine1-ip>
# Output: docker swarm join --token SWMTKN-... <machine1-ip>:2377
```

**On Machine 2 (joins as worker):**
```bash
docker swarm join --token SWMTKN-... <machine1-ip>:2377
```

Verify cluster:
```bash
docker node ls   # run on Machine 1
```

### Deployment labels

In `docker-stack.yml`, use `deploy.placement.constraints` to pin services to specific nodes:

```yaml
services:
  eureka:
    image: zync/eureka:latest
    deploy:
      placement:
        constraints:
          - node.hostname == machine1
      replicas: 1
      restart_policy:
        condition: on-failure

  movie:
    image: zync/movie:latest
    deploy:
      placement:
        constraints:
          - node.hostname == machine2
      replicas: 1
```

### Networking

```yaml
networks:
  zync-net:
    driver: overlay      # spans all nodes in the Swarm
    attachable: true     # allows non-swarm containers to attach (useful for debugging)
```

All services join `zync-net`. Redis on Node 1 is reachable from Movie Service on Node 2 as
`zync-redis:6379` — no IP configuration needed.

### Build and push images

Swarm does not build images on deployment. You must pre-build and push to a registry:

```bash
# Build all images
docker build -f authservice/Dockerfile -t zync/auth:latest .
docker build -f userservice/Dockerfile -t zync/user:latest .
# ... repeat for each service

# Push to a registry (Docker Hub or a private registry)
docker push zync/auth:latest
docker push zync/user:latest
```

Or use a local registry if machines are on the same network:
```bash
# Machine 1: run a local registry
docker service create --name registry -p 5000:5000 registry:2

# Tag and push to local registry
docker build -f authservice/Dockerfile -t localhost:5000/zync/auth:latest .
docker push localhost:5000/zync/auth:latest
```

### Deploy and manage

```bash
# Deploy the full stack
docker stack deploy -c docker-stack.yml zync

# Check service status
docker stack services zync
docker stack ps zync

# Scale a service up (add replicas)
docker service scale zync_movie=2

# Rolling update after rebuilding image
docker service update --image zync/auth:v2 zync_auth

# Tear down
docker stack rm zync
```

### Swarm-specific stack file structure

```yaml
version: "3.9"

services:

  # ── Infrastructure ────────────────────────────────────────
  redis:
    image: redis:7-alpine
    networks: [zync-net]
    deploy:
      placement:
        constraints: [node.hostname == machine1]
    volumes:
      - redis_data:/data

  kafka:
    image: apache/kafka:3.9.0
    networks: [zync-net]
    environment:
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:19092,PLAINTEXT_HOST://machine1-ip:9092
    deploy:
      placement:
        constraints: [node.hostname == machine1]

  # ── Core services ─────────────────────────────────────────
  eureka:
    image: zync/eureka:latest
    networks: [zync-net]
    ports: ["8761:8761"]
    deploy:
      placement:
        constraints: [node.hostname == machine1]

  gateway:
    image: zync/gateway:latest
    networks: [zync-net]
    ports: ["8080:8080"]
    environment:
      - EUREKA_SERVER_URL=http://eureka:8761/eureka
    deploy:
      placement:
        constraints: [node.hostname == machine1]

  # ── Media services ────────────────────────────────────────
  movie:
    image: zync/movie:latest
    networks: [zync-net]
    environment:
      - EUREKA_SERVER_URL=http://eureka:8761/eureka
      - SPRING_KAFKA_BOOTSTRAP_SERVERS=kafka:19092
      - SPRING_REDIS_HOST=redis
    deploy:
      placement:
        constraints: [node.hostname == machine2]

networks:
  zync-net:
    driver: overlay
    attachable: true

volumes:
  redis_data:
    driver: local
```

### Secrets management in Swarm

Swarm has a built-in secrets store — safer than env vars in files:

```bash
# Create secrets
echo "your-supabase-password" | docker secret create db_password -
echo "your-jwt-secret"        | docker secret create jwt_secret -

# Reference in stack file
services:
  auth:
    secrets:
      - db_password
      - jwt_secret
    environment:
      - DB_PASSWORD_FILE=/run/secrets/db_password
      - JWT_SECRET_FILE=/run/secrets/jwt_secret

secrets:
  db_password:
    external: true
  jwt_secret:
    external: true
```

### Pros and Cons

| Pro | Con |
|---|---|
| Overlay network — no IP management across machines | Must pre-build and push images to a registry |
| Built-in load balancing across replicas | `docker swarm init` setup required on every machine |
| Swarm secrets store — secure credential management | Harder to share with someone new to Docker |
| `docker service scale movie=3` for instant scaling | No automatic re-scheduling on node failure (unlike k8s) |
| Rolling updates with zero downtime | Swarm is less actively developed than Kubernetes |

---

## Option C — Kubernetes (k3s)

### How it works

Kubernetes (k8s) is the industry standard for container orchestration. k3s is a lightweight
distribution of k8s — a single binary, minimal RAM overhead, works on VMs, laptops, and
Raspberry Pis. Suitable for this project without the full k8s operational burden.

In k8s, each service is described by two resources:
- **Deployment** — how many replicas, which image, env vars, resource limits
- **Service** — stable DNS name and port that other pods use to reach this deployment

Services discover each other by DNS name (e.g., `zync-auth.zync.svc.cluster.local` or just
`zync-auth` within the same namespace).

### Prerequisites on each machine

```bash
# Machine 1 — k3s server (control plane)
curl -sfL https://get.k3s.io | sh -
# Get join token
cat /var/lib/rancher/k3s/server/node-token

# Machine 2 — k3s agent (worker)
curl -sfL https://get.k3s.io | K3S_URL=https://<machine1-ip>:6443 \
  K3S_TOKEN=<node-token> sh -

# Verify cluster (from Machine 1)
kubectl get nodes
```

### Project structure for k8s manifests

```
infra/k8s/
  namespace.yaml              zync namespace
  configmap.yaml              shared non-secret config (Eureka URL, Kafka host, etc.)
  secrets.yaml                base64-encoded credentials (gitignored)
  services/
    infra/
      redis-deployment.yaml
      redis-service.yaml
      kafka-deployment.yaml
      kafka-service.yaml
      hazelcast-deployment.yaml
      prometheus-deployment.yaml
      grafana-deployment.yaml
      jaeger-deployment.yaml
      nginx-deployment.yaml
    core/
      eureka-deployment.yaml
      eureka-service.yaml
      gateway-deployment.yaml
      gateway-service.yaml        # LoadBalancer type — exposes port 8080 externally
      auth-deployment.yaml
      auth-service.yaml
      user-deployment.yaml
      user-service.yaml
    chat/
      chat-deployment.yaml
      chat-service.yaml
    media/
      movie-deployment.yaml
      movie-service.yaml
      streaming-deployment.yaml
      streaming-service.yaml
      watchparty-deployment.yaml
      watchparty-service.yaml
      notification-deployment.yaml
      notification-service.yaml
  astra-secret.yaml            Astra bundle as a k8s Secret (base64-encoded zip)
  kustomization.yaml           Kustomize root — apply everything at once
```

### Example manifest — Auth Service

```yaml
# infra/k8s/services/core/auth-deployment.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: zync-auth
  namespace: zync
spec:
  replicas: 1
  selector:
    matchLabels:
      app: zync-auth
  template:
    metadata:
      labels:
        app: zync-auth
    spec:
      containers:
        - name: auth
          image: zync/auth:latest
          ports:
            - containerPort: 8081   # HTTP
            - containerPort: 9081   # gRPC
          env:
            - name: EUREKA_SERVER_URL
              valueFrom:
                configMapKeyRef:
                  name: zync-config
                  key: eureka.url
            - name: SPRING_DATASOURCE_PASSWORD
              valueFrom:
                secretKeyRef:
                  name: zync-secrets
                  key: db-password
          resources:
            requests:
              memory: "512Mi"
              cpu: "250m"
            limits:
              memory: "1Gi"
              cpu: "500m"
          readinessProbe:
            httpGet:
              path: /actuator/health/readiness
              port: 8081
            initialDelaySeconds: 30
            periodSeconds: 10
          livenessProbe:
            httpGet:
              path: /actuator/health/liveness
              port: 8081
            initialDelaySeconds: 60
            periodSeconds: 15
---
apiVersion: v1
kind: Service
metadata:
  name: zync-auth
  namespace: zync
spec:
  selector:
    app: zync-auth
  ports:
    - name: http
      port: 8081
      targetPort: 8081
    - name: grpc
      port: 9081
      targetPort: 9081
```

### Astra DB bundle as a k8s Secret

The gitignored bundle file is encoded into a k8s Secret and mounted as a volume:

```bash
# Encode bundle to base64
base64 -i infra/astra/secure-connect-zync-db.zip | tr -d '\n' > /tmp/bundle.b64
base64 -i infra/astra/zync_db-token.json         | tr -d '\n' > /tmp/token.b64
```

```yaml
# infra/k8s/astra-secret.yaml  (gitignored — never commit)
apiVersion: v1
kind: Secret
metadata:
  name: astra-bundle
  namespace: zync
type: Opaque
data:
  secure-connect-zync-db.zip: <base64-encoded-content>
  zync_db-token.json: <base64-encoded-content>
```

Mount in the Chat/WatchParty deployments:
```yaml
volumes:
  - name: astra-bundle
    secret:
      secretName: astra-bundle
containers:
  - name: chat
    volumeMounts:
      - name: astra-bundle
        mountPath: /app/astra
        readOnly: true
```

### Node assignment

Use labels to pin services to specific machines:

```bash
# Label the nodes
kubectl label node machine1 role=core
kubectl label node machine2 role=media
```

```yaml
# In deployment spec
spec:
  template:
    spec:
      nodeSelector:
        role: core       # or "media" for Machine 2 services
```

### Deploy and manage

```bash
# Apply everything at once
kubectl apply -f infra/k8s/

# Or with Kustomize
kubectl apply -k infra/k8s/

# Watch pod status
kubectl get pods -n zync -w

# Check logs
kubectl logs -n zync deployment/zync-auth -f

# Scale up Movie Service
kubectl scale deployment zync-movie -n zync --replicas=2

# Rolling update after pushing new image
kubectl set image deployment/zync-auth auth=zync/auth:v2 -n zync
kubectl rollout status deployment/zync-auth -n zync

# Rollback
kubectl rollout undo deployment/zync-auth -n zync
```

### Pros and Cons

| Pro | Con |
|---|---|
| Industry standard — every cloud supports it | Steepest learning curve of the three options |
| Automatic pod restart on crash or OOM kill | Requires kubectl and k3s/minikube setup on every machine |
| Built-in rolling deploys and rollbacks | Manifests are verbose (Deployment + Service per service = 18+ YAML files) |
| Resource limits prevent one service starving others | Overkill for demo/showcase — more complexity than value |
| Kustomize overlays — one base, customized per environment | Secrets in YAML require base64 encoding (not true encryption) |
| Horizontal Pod Autoscaler — scale by CPU/RAM automatically | Cold start: cluster init adds 2-3 minutes before first service is up |

---

## Comparison Summary

| Criteria | Option A: Compose Profiles | Option B: Docker Swarm | Option C: k3s Kubernetes |
|---|---|---|---|
| **Setup time** | ~30 min | ~1 hour | ~2-3 hours |
| **Demo handoff** | Clone repo + fill `.env` | Push images to registry | Install k3s + apply manifests |
| **Cross-machine networking** | Manual IP config in `.env` | Automatic overlay network | Automatic cluster DNS |
| **Service discovery** | Eureka (already built-in) | Eureka + overlay DNS | Eureka + k8s Service DNS |
| **Scaling** | Edit compose, restart | `docker service scale X=N` | `kubectl scale deployment X --replicas=N` |
| **Secret management** | `.env` file | Swarm secrets store | k8s Secrets (base64) |
| **Failure recovery** | Manual restart | Automatic replica restart | Automatic pod restart |
| **Build pipeline** | Build-on-run (multi-stage) | Pre-build + push to registry | Pre-build + push to registry |
| **Learning curve** | Low | Medium | High |
| **Best for** | Demo / dev sharing | Team staging | Production |

---

## Implementation Roadmap (Option A)

The following steps will be executed one at a time, stopping after each for review:

| Step | Work |
|---|---|
| **D1** | Create `Dockerfile` for each of the 9 services (identical pattern, different module name) |
| **D2** | Refactor all `application.properties` gRPC host/port values to be environment-variable-driven |
| **D3** | Create `docker-compose.yml` with `infra`, `core`, `chat`, `media` profiles |
| **D4** | Create `.env.example` template with all required variables documented |
| **D5** | Test single-machine run: `--profile infra --profile core --profile chat --profile media` |
| **D6** | Test two-machine split: Machine 1 (`infra + core`), Machine 2 (`chat + media`) |
| **D7** | Write `DOCKER_README.md` — step-by-step handoff guide for demo recipients |

---

## Notes on the Astra DB Bundle

The Astra DB secure connect bundle (`infra/astra/secure-connect-zync-db.zip`) and token
(`infra/astra/zync_db-token.json`) are gitignored and contain credentials. They must be shared
out-of-band (e.g., a shared drive, encrypted zip, or direct handoff) and placed in `infra/astra/`
before running any containerized version of Chat Service or Watch Party Service.

All three options volume-mount these files — they are never baked into images.
