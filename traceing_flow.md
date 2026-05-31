# ZYNC Observability Guide — Tracing, Metrics & Logs

---

## The Three Pillars (and what each tool does)

| Tool | What it gives you | URL |
|---|---|---|
| **Jaeger** | **Traces** — follow one request across all services | `http://localhost:16686` |
| **Prometheus** | **Metrics** — numbers over time (request count, latency, error rate) | `http://localhost:9090` |
| **Grafana** | **Dashboards** — visual graphs of Prometheus metrics + Jaeger traces in one place | `http://localhost:3000` (admin/admin) |
| **Log files** | **Logs** — text output from each service | `logs/{servicename}.log` |

Think of it this way:
- **Logs** = "what happened" (text)
- **Metrics** = "how much / how fast" (numbers)
- **Traces** = "where did the request go" (visual waterfall)

---

## 1. TRACING (Jaeger) — "Follow one request across 5 services"

### How it works in your ZYNC stack

```
Client sends POST /api/v1/chat/messages
       │
       ▼
┌─ API Gateway (8080) ─────────────────────────────┐
│  TraceGlobalFilter generates:                     │
│    traceparent: 00-{traceId}-{spanId}-01          │
│  Attaches to downstream request as HTTP header    │
└───────────────────────┬───────────────────────────┘
                        │ HTTP (with traceparent header)
                        ▼
┌─ Chat Service (8086) ─────────────────────────────┐
│  OTel agent auto-reads traceparent                 │
│  Creates CHILD span (same traceId, new spanId)     │
│  Calls UserService via gRPC to validate sender     │
│    → TraceClientInterceptor injects traceparent    │
│      into gRPC metadata                            │
└─────────┬──────────────────────────┬──────────────┘
          │ gRPC                     │ Kafka
          ▼                          ▼
┌─ User Service (8082) ┐   ┌─ Notification Service ─┐
│  TraceServerInterceptor│   │  KafkaTraceExtractor   │
│  reads traceparent     │   │  reads traceparent     │
│  from gRPC metadata    │   │  from Kafka headers    │
│  Same traceId!         │   │  Same traceId!         │
└────────────────────────┘   └────────────────────────┘
```

**Key rule**: The `traceId` never changes. Every service creates its own `spanId` but keeps the same `traceId`. That's how Jaeger links them all together.

### Where traces get sent

Each service runs with the **OpenTelemetry Java Agent** (`-javaagent`). Your `otel.properties` says:
```
otel.exporter.otlp.endpoint=http://localhost:4317  → Jaeger's OTLP gRPC port
otel.traces.exporter=otlp
```
So every span from every service is automatically shipped to Jaeger over gRPC port 4317. **Zero manual code needed** — the agent auto-instruments Spring MVC, gRPC, JDBC, Kafka, and Redis.

### How to use Jaeger (step by step)

1. **Open** `http://localhost:16686`
2. **Left sidebar** → select a service from the dropdown (e.g., `zync-chat-service`)
3. **Click "Find Traces"** → you see a list of recent traces
4. **Click any trace** → you see a **waterfall timeline**:
   ```
   ┌── zync-gateway          [2ms]  ──────────────────────────────────┐
   │  └── zync-chat-service   [45ms] ────────────────────────────┐    │
   │     ├── POST /api/chat/messages  [12ms]                      │    │
   │     ├── gRPC UserService.GetUser [8ms]  ← call to user svc  │    │
   │     ├── INSERT cassandra         [15ms] ← DB write           │    │
   │     └── Kafka produce            [3ms]  ← async event        │    │
   └──────────────────────────────────────────────────────────────┘
   ```
5. Each bar (span) shows: **service name, operation, duration, status (OK/ERROR)**
6. Click a span → see **tags** (HTTP method, URL, status code, user ID, error message)

### Real debugging scenarios

| Problem | What you do in Jaeger |
|---|---|
| "User says message didn't send" | Search by `X-Request-ID` tag → see exactly where it failed |
| "Chat is slow" | Search traces > 500ms → waterfall shows which span is the bottleneck |
| "gRPC call failing" | Look for red (error) spans → click → see the gRPC status code and error message |
| "Kafka consumer not processing" | Check if the produce span exists → if yes, problem is consumer-side |

### Searching in Jaeger

- **By service**: dropdown → pick service
- **By operation**: e.g., `POST /api/v1/chat/messages`
- **By tag**: `http.status_code=500` or `user.id=usr_abc123`
- **By duration**: min/max duration to find slow requests
- **By trace ID**: paste a trace ID directly in the search bar (useful when you grab it from logs)

---

## 2. LOGS — "What happened in each service"

### Where are the logs?

```
ZYNC-BackEnd/
  logs/
    authservice.log
    userservice.log
    chatservice.log        ← not created yet, will appear when chat runs
    zync-eureka.log
    zync-gateway.log
    movieservice.log       ← future
    streamingservice.log   ← future
    watchpartyservice.log  ← future
```

Each service writes to its own file. The orchestrator (`start-dev.sh`) redirects stdout to these files.

### What a log line looks like (structured JSON via logback)

```json
{
  "timestamp":   "2026-04-02T10:05:00.123Z",
  "level":       "INFO",
  "service":     "zync-chat-service",
  "traceId":     "a1b2c3d4e5f60000a1b2c3d4e5f60000",
  "spanId":      "00f067aa0ba902b7",
  "requestId":   "550e8400-e29b-41d4-a716-446655440000",
  "userId":      "usr_abc123",
  "message":     "Message saved to database"
}
```

### How to use logs for debugging

```bash
# Follow a service log in real-time
tail -f logs/chatservice.log

# Find all logs for one trace (across ALL services)
grep "a1b2c3d4e5f60000" logs/*.log

# Find all errors in chat service
grep '"level":"ERROR"' logs/chatservice.log

# Find all logs for a specific user
grep "usr_abc123" logs/*.log

# Find slow operations
grep -E '"durationMs":[5-9][0-9]{2,}' logs/*.log
```

### The bridge: Logs ↔ Jaeger

Every log line has `traceId`. Every Jaeger trace has the same `traceId`. So:
1. You see an error in the log → grab the `traceId`
2. Paste it into Jaeger search → see the full waterfall across all services
3. Reverse: you see a failing trace in Jaeger → grab the `traceId` → grep logs for the full story

---

## 3. METRICS (Prometheus) — "How many, how fast, how often"

### How it works

Your services expose metrics at `/actuator/prometheus` (Spring Boot Actuator + Micrometer). Prometheus **pulls** (scrapes) these endpoints every 15 seconds (configured in your `prometheus.yml`).

```
Prometheus (every 15s) ──scrape──→ Gateway :8080/actuator/prometheus
                       ──scrape──→ Auth    :8081/actuator/prometheus
                       ──scrape──→ User    :8082/actuator/prometheus
                       ──scrape──→ Chat    :8086/actuator/prometheus
                       ──scrape──→ ... (all 9 targets)
```

### What metrics exist (automatically from Spring Boot)

| Metric | What it tells you |
|---|---|
| `http_server_requests_seconds_count` | Total number of HTTP requests |
| `http_server_requests_seconds_sum` | Total time spent handling requests |
| `http_server_requests_seconds_bucket` | Latency histogram (p50, p95, p99) |
| `jvm_memory_used_bytes` | Memory usage per service |
| `jvm_threads_live_threads` | Thread count |
| `hikaricp_connections_active` | Active DB connections |
| `kafka_consumer_records_consumed_total` | Kafka messages consumed |
| `grpc_server_requests_total` | gRPC calls received |

### How to use Prometheus (step by step)

1. **Open** `http://localhost:9090`
2. **Type a query** in the search bar (called PromQL):

```promql
# Total requests to chat service in last 5 minutes
rate(http_server_requests_seconds_count{service="zync-chat-service"}[5m])

# 95th percentile latency for auth service
histogram_quantile(0.95, rate(http_server_requests_seconds_bucket{service="zync-auth-service"}[5m]))

# Error rate (5xx responses)
rate(http_server_requests_seconds_count{status=~"5.."}[5m])

# JVM memory usage
jvm_memory_used_bytes{area="heap"}
```

3. Click **"Graph"** tab → see a time-series chart
4. Click **"Table"** tab → see current values

### When to use Prometheus directly

- Quick ad-hoc queries ("is auth service getting more errors than usual?")
- Checking if a service is up: `up{job="zync-chat-service"}` → returns 1 (up) or 0 (down)
- Debugging a specific metric value

---

## 4. GRAFANA — "Pretty dashboards that combine everything"

### How it connects

Grafana doesn't collect anything itself. It's a **visualization layer** that reads from:
- **Prometheus** → for metrics (already auto-configured as default datasource)
- **Jaeger** → for traces (already auto-configured as datasource)

### How to use Grafana (step by step)

1. **Open** `http://localhost:3000` → login: `admin` / `admin`
2. **Left sidebar** → "Explore"
3. **Top dropdown** → pick datasource:
    - Pick **"Prometheus"** → write PromQL queries, see graphs
    - Pick **"Jaeger"** → search traces by service/operation/tags (same as Jaeger UI but inside Grafana)

### Building a dashboard

1. **Left sidebar** → "Dashboards" → "New Dashboard" → "Add visualization"
2. Pick **Prometheus** as data source
3. Enter a query, e.g.:
   ```promql
   rate(http_server_requests_seconds_count{service="zync-chat-service"}[5m])
   ```
4. Choose visualization type (time series, gauge, stat, bar chart)
5. Save → now you have a persistent dashboard

### Recommended panels to create

| Panel | PromQL | Type |
|---|---|---|
| Request Rate (all services) | `sum(rate(http_server_requests_seconds_count[5m])) by (service)` | Time series |
| Error Rate | `sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m])) by (service)` | Time series |
| P95 Latency | `histogram_quantile(0.95, sum(rate(http_server_requests_seconds_bucket[5m])) by (le, service))` | Time series |
| JVM Heap Usage | `jvm_memory_used_bytes{area="heap"} / jvm_memory_max_bytes{area="heap"}` | Gauge |
| Active DB Connections | `hikaricp_connections_active` | Stat |
| Services Up/Down | `up` | Stat (green=1, red=0) |

### The killer feature: Trace-to-logs correlation

In Grafana Explore:
1. Pick Jaeger datasource → find a slow trace
2. Click a span → click **"Logs for this span"** → jumps to the log lines for that exact operation
3. This only works if your logs include the `traceId` field (which yours do via the structured logback config)

---

## 5. PUTTING IT ALL TOGETHER — A Real Debugging Scenario

**Scenario**: A user reports "my message didn't send."

### Step 1: Check Grafana dashboard
- Open Grafana → your "ZYNC Overview" dashboard
- See a spike in 5xx errors on `zync-chat-service` starting 10 minutes ago
- Error rate graph shows it's the `/api/v1/chat/messages` endpoint

### Step 2: Drill into Jaeger
- Open Jaeger (or Grafana → Explore → Jaeger)
- Service: `zync-chat-service`, Operation: `POST /api/v1/chat/messages`
- Filter: `error=true`, last 15 minutes
- See 47 failed traces → click one
- **Waterfall shows:**
  ```
  Gateway     ✅ [2ms]
  ChatService ❌ [timeout after 5000ms]
    └── gRPC UserService.GetUser ❌ [5000ms DEADLINE_EXCEEDED]
  ```
- **Root cause**: UserService is not responding → gRPC call times out → ChatService returns 500

### Step 3: Check User Service
- Prometheus: `up{job="zync-user-service"}` → returns **0** → service is down!
- Or: `jvm_memory_used_bytes{service="zync-user-service"}` → heap at 100% → OOM
- Check logs: `grep "OutOfMemoryError" logs/userservice.log`

### Step 4: Fix
- Restart User Service → errors clear → dashboard goes green

**Total debugging time: 2 minutes** (vs. hours without observability).

---

## Quick Reference Card

| I want to... | Go to... | Do this... |
|---|---|---|
| Follow one request across all services | Jaeger `localhost:16686` | Search by trace ID or service+operation |
| See if a service is healthy | Prometheus `localhost:9090` | Query: `up{job="zync-chat-service"}` |
| See request rate / error rate / latency | Grafana `localhost:3000` | Dashboard with PromQL panels |
| Read detailed error messages | Log files `logs/*.log` | `grep "traceId" logs/*.log` |
| Find slow requests | Jaeger | Set min duration filter (e.g., 500ms) |
| Find all actions by one user | Logs | `grep "usr_abc123" logs/*.log` |
| See gRPC call failures | Jaeger | Filter by `error=true` on gRPC spans |
| Monitor JVM memory / threads | Grafana + Prometheus | `jvm_memory_used_bytes`, `jvm_threads_live_threads` |
| Check Kafka consumer lag | Prometheus | `kafka_consumer_lag` metric |
| See which services are registered | Eureka `localhost:8761` | Dashboard shows all registered instances |

---

## How data flows between the tools

```
Your Services (Auth, User, Chat, etc.)
     │                    │                      │
     │ /actuator/prometheus │ OTLP gRPC (:4317)   │ stdout → file
     │ (every 15s pull)     │ (auto, real-time)    │
     ▼                      ▼                      ▼
 Prometheus              Jaeger              Log Files
     │                      │                (logs/*.log)
     │                      │
     └──────────┬───────────┘
                ▼
             Grafana
        (unified dashboards)
```

No extra code needed. The OpenTelemetry Java agent (attached via `-javaagent` flag) auto-instruments everything. Prometheus scrapes `/actuator/prometheus`. Logs go to files. Grafana reads from both Prometheus and Jaeger.
