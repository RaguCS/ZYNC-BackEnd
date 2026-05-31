#!/usr/bin/env zsh
# ╔══════════════════════════════════════════════════════════════════════════╗
# ║  ZYNC Backend — Development Orchestrator                                ║
# ║                                                                          ║
# ║  Starts the entire ZYNC platform in the correct dependency order:       ║
# ║    1. Colima (container runtime)                                        ║
# ║    2. Docker Compose (Redis, Kafka, Hazelcast, Jaeger, Prometheus, etc) ║
# ║    3. Maven build (shared modules + all service JARs)                   ║
# ║    4. Eureka Server (service discovery — must be up before services)    ║
# ║    5. API Gateway (entry point — registers with Eureka)                 ║
# ║    6. Auth Service (no service deps, User Service calls it)             ║
# ║    7. User Service (Auth calls it via gRPC)                             ║
# ║    8. Chat Service (depends on Auth + User via gRPC, Kafka)             ║
# ║    9. Movie Service (standalone, Hazelcast cache)                       ║
# ║   10. Streaming Service (depends on Movie via gRPC)                     ║
# ║   11. Watch Party Service (depends on User + Streaming via gRPC)        ║
# ║   12. Notification Service (Kafka consumer — depends on all producers)  ║
# ║                                                                          ║
# ║  Usage:                                                                  ║
# ║    ./start-dev.sh              # start everything                       ║
# ║    ./start-dev.sh --infra      # infra only (Colima + Docker Compose)   ║
# ║    ./start-dev.sh --services   # services only (skip infra)             ║
# ║    ./start-dev.sh --stop       # stop everything                        ║
# ║    ./start-dev.sh --status     # show status of all components          ║
# ╚══════════════════════════════════════════════════════════════════════════╝

set -euo pipefail

# ── Project root (wherever this script lives) ──
SCRIPT_DIR="$(cd "$(dirname "${(%):-%x}")" && pwd)"
PROJECT_ROOT="$SCRIPT_DIR"
LOG_DIR="$PROJECT_ROOT/logs"
PID_DIR="$PROJECT_ROOT/.pids"
AGENT_JAR="$PROJECT_ROOT/infra/otel/opentelemetry-javaagent.jar"
OTEL_CONFIG="$PROJECT_ROOT/infra/otel/otel.properties"

# ── Colima Docker socket (ensure docker CLI works even without DOCKER_HOST in env) ──
if [ -S "${HOME}/.colima/default/docker.sock" ]; then
  export DOCKER_HOST="unix://${HOME}/.colima/default/docker.sock"
fi

# ── Colors ──
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
BOLD='\033[1m'
NC='\033[0m'

# ── Service definitions (order matters!) ──
# Format: "module_dir:service_name:http_port"
typeset -a SERVICES=(
  "zync-eureka:zync-eureka:8761"
  "zync-gateway:zync-gateway:8080"
  "authservice:zync-auth-service:8081"
  "userservice:zync-user-service:8082"
  "chatservice:zync-chat-service:8086"
  "movieservice:zync-movie-service:8083"
  "streamingservice:zync-streaming-service:8084"
  "watchpartyservice:zync-watchparty-service:8085"
  "notificationandcacheservice:zync-notification-service:8087"
)

# ────────────────────────────────────────────────────────────
#  Helpers
# ────────────────────────────────────────────────────────────

print_banner() {
  echo ""
  echo "${CYAN}╔══════════════════════════════════════════════════╗${NC}"
  echo "${CYAN}║${NC}  ${BOLD}ZYNC Backend — Development Orchestrator${NC}        ${CYAN}║${NC}"
  echo "${CYAN}╚══════════════════════════════════════════════════╝${NC}"
  echo ""
}

log_step() { echo "${GREEN}▸${NC} ${BOLD}$1${NC}"; }
log_info() { echo "  ${CYAN}ℹ${NC} $1"; }
log_warn() { echo "  ${YELLOW}⚠${NC} $1"; }
log_error() { echo "  ${RED}✗${NC} $1"; }
log_ok() { echo "  ${GREEN}✓${NC} $1"; }

ensure_dirs() { mkdir -p "$LOG_DIR" "$PID_DIR"; }

# ────────────────────────────────────────────────────────────
#  Colima
# ────────────────────────────────────────────────────────────

start_colima() {
  log_step "Starting Colima..."
  if colima status 2>&1 | grep -q "is running"; then
    log_ok "Colima is already running"
  else
    colima start --cpu 4 --memory 6 --disk 60 2>&1 | tail -3
    log_ok "Colima started"
  fi
}

stop_colima() {
  log_step "Stopping Colima..."
  if colima status 2>&1 | grep -q "is running"; then
    colima stop 2>&1 | tail -2
    log_ok "Colima stopped"
  else
    log_info "Colima is not running"
  fi
}

# ────────────────────────────────────────────────────────────
#  Docker Compose
# ────────────────────────────────────────────────────────────

start_docker_compose() {
  log_step "Starting Docker Compose infrastructure..."
  cd "$PROJECT_ROOT"
  docker compose -f docker-compose.dev.yml up -d 2>&1 | tail -10
  log_ok "Docker Compose started (Redis, Kafka, Hazelcast, Jaeger, Prometheus, Grafana, Nginx)"

  log_info "Waiting for Redis (port 6379)..."
  local elapsed=0
  while [ $elapsed -lt 30 ]; do
    lsof -i ":6379" -sTCP:LISTEN >/dev/null 2>&1 && break
    sleep 2; elapsed=$((elapsed + 2))
  done

  log_info "Waiting for Kafka (port 9092)..."
  elapsed=0
  while [ $elapsed -lt 60 ]; do
    lsof -i ":9092" -sTCP:LISTEN >/dev/null 2>&1 && break
    sleep 2; elapsed=$((elapsed + 2))
  done

  log_ok "All infrastructure containers healthy"
}

stop_docker_compose() {
  log_step "Stopping Docker Compose infrastructure..."
  cd "$PROJECT_ROOT"
  docker compose -f docker-compose.dev.yml down 2>&1 | tail -5
  log_ok "Docker Compose stopped"
}

# ────────────────────────────────────────────────────────────
#  Maven Build
# ────────────────────────────────────────────────────────────

build_all() {
  log_step "Building shared modules (zync-proto, zync-common)..."
  cd "$PROJECT_ROOT"
  mvn install -pl zync-proto,zync-common -DskipTests -q 2>&1
  log_ok "Shared modules installed to local .m2"

  log_step "Building all service JARs..."
  # Build core modules (part of reactor)
  mvn package -pl zync-eureka,zync-gateway -DskipTests -q 2>&1
  log_ok "Eureka + Gateway built"

  # Build standalone services
  for svc in authservice userservice chatservice movieservice streamingservice watchpartyservice notificationandcacheservice; do
    cd "$PROJECT_ROOT/$svc"
    mvn package -DskipTests -q 2>&1
  done
  cd "$PROJECT_ROOT"
  log_ok "All 7 service JARs built"
}

# ────────────────────────────────────────────────────────────
#  OpenTelemetry Agent
# ────────────────────────────────────────────────────────────

download_otel_agent() {
  if [ -f "$AGENT_JAR" ]; then
    log_ok "OTEL agent present — all services will report to Jaeger"
    return 0
  fi
  log_step "Downloading OpenTelemetry Java Agent..."
  mkdir -p "$PROJECT_ROOT/infra/otel"
  if curl -sL \
    "https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/latest/download/opentelemetry-javaagent.jar" \
    -o "$AGENT_JAR"; then
    log_ok "OTEL agent downloaded → $AGENT_JAR"
  else
    log_warn "OTEL agent download failed — services will start without Jaeger tracing"
  fi
}

# ────────────────────────────────────────────────────────────
#  Service Lifecycle
# ────────────────────────────────────────────────────────────

find_jar() {
  local module_dir=$1
  local jar_path
  jar_path=$(find "$PROJECT_ROOT/$module_dir/target" -maxdepth 1 -name "*.jar" ! -name "*-sources.jar" ! -name "*.jar.original" 2>/dev/null | head -1)
  echo "$jar_path"
}

start_service() {
  local module_dir=$1
  local service_name=$2
  local http_port=$3
  local pid_file="$PID_DIR/${module_dir}.pid"
  local log_file="$LOG_DIR/${service_name}.log"

  # Already running?
  if [ -f "$pid_file" ] && kill -0 "$(cat "$pid_file")" 2>/dev/null; then
    log_ok "$service_name is already running (PID $(cat "$pid_file"))"
    return 0
  fi

  # Also check if port is already bound (e.g. from IntelliJ)
  if lsof -i ":$http_port" -sTCP:LISTEN >/dev/null 2>&1; then
    log_warn "$service_name port $http_port already in use (external process) — skipping"
    return 0
  fi

  local jar_path
  jar_path=$(find_jar "$module_dir")
  if [ -z "$jar_path" ] || [ ! -f "$jar_path" ]; then
    log_error "$service_name — JAR not found in $module_dir/target/. Run build first."
    return 1
  fi

  log_step "Starting $service_name (port $http_port)..."

  # Build JVM args
  local -a jvm_args=()
  if [ -f "$AGENT_JAR" ]; then
    jvm_args+=("-javaagent:$AGENT_JAR")
    jvm_args+=("-Dotel.javaagent.configuration-file=$OTEL_CONFIG")
    jvm_args+=("-Dotel.service.name=$service_name")
  fi

  # Start with java -jar (direct, no Maven overhead)
  nohup java "${jvm_args[@]}" -jar "$jar_path" \
    --logging.file.name="$log_file" \
    > "$log_file" 2>&1 &
  local pid=$!
  echo "$pid" > "$pid_file"

  # Wait for health
  log_info "Waiting for $service_name on port $http_port (PID $pid)..."
  if wait_for_service "$http_port" 120 "$service_name"; then
    log_ok "$service_name ready (PID $pid, port $http_port)"
  else
    log_error "$service_name failed to start within timeout — check $log_file"
    return 1
  fi
}

stop_service() {
  local module_dir=$1
  local service_name=$2
  local http_port=$3
  local pid_file="$PID_DIR/${module_dir}.pid"

  if [ -f "$pid_file" ]; then
    local pid
    pid=$(cat "$pid_file")
    if kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      # Wait up to 10s for graceful shutdown
      local count=0
      while kill -0 "$pid" 2>/dev/null && [ $count -lt 10 ]; do
        sleep 1
        count=$((count + 1))
      done
      if kill -0 "$pid" 2>/dev/null; then
        kill -9 "$pid" 2>/dev/null || true
      fi
      log_ok "$service_name stopped (PID $pid)"
    else
      log_info "$service_name was not running (stale PID $pid)"
    fi
    rm -f "$pid_file"
  else
    log_info "$service_name — no PID file"
  fi

  # Kill any orphaned JVM still bound to the port
  local orphans
  orphans=$(lsof -ti ":${http_port}" -sTCP:LISTEN 2>/dev/null || true)
  if [ -n "$orphans" ]; then
    echo "$orphans" | xargs kill -9 2>/dev/null || true
    log_info "Killed orphan process on port ${http_port}"
  fi
}

wait_for_service() {
  local port=$1
  local timeout=$2
  local name=$3
  local elapsed=0

  # Wait for port to open
  while [ $elapsed -lt $timeout ]; do
    if lsof -i ":$port" -sTCP:LISTEN >/dev/null 2>&1; then
      break
    fi
    sleep 2
    elapsed=$((elapsed + 2))
  done

  if [ $elapsed -ge $timeout ]; then
    log_error "$name did not bind to port $port within ${timeout}s"
    return 1
  fi

  # Poll /actuator/health until UP (up to 60s extra)
  local health_elapsed=0
  while [ $health_elapsed -lt 60 ]; do
    local health_status
    health_status=$(curl -s --noproxy localhost --max-time 3 \
      "http://localhost:${port}/actuator/health" 2>/dev/null \
      | python3 -c "import sys,json; print(json.load(sys.stdin).get('status',''))" 2>/dev/null \
      || echo "")
    if [ "$health_status" = "UP" ]; then
      return 0
    fi
    sleep 2
    health_elapsed=$((health_elapsed + 2))
  done

  log_warn "$name: port open but /actuator/health not UP — continuing anyway"
  return 0
}

# ────────────────────────────────────────────────────────────
#  Kafka Topics
# ────────────────────────────────────────────────────────────

create_kafka_topics() {
  local script="$PROJECT_ROOT/infra/kafka/create-topics.sh"
  if [ -f "$script" ]; then
    log_step "Creating Kafka topics..."
    bash "$script" 2>&1 | grep -E "(→|✓|✅|Done|Created)" || true
    log_ok "Kafka topics ready"
  else
    log_warn "Kafka topic script not found — skipping"
  fi
}

# ────────────────────────────────────────────────────────────
#  Commands
# ────────────────────────────────────────────────────────────

cmd_start_all() {
  print_banner
  ensure_dirs

  echo "${BOLD}── Phase 1: Infrastructure ──${NC}"
  start_colima
  start_docker_compose
  create_kafka_topics

  echo ""
  echo "${BOLD}── Phase 2: Build ──${NC}"
  build_all
  download_otel_agent

  echo ""
  echo "${BOLD}── Phase 3: Services (in dependency order) ──${NC}"
  local -a failed_services=()
  for entry in "${SERVICES[@]}"; do
    local module_dir="${entry%%:*}"
    local rest="${entry#*:}"
    local service_name="${rest%%:*}"
    local http_port="${rest#*:}"
    start_service "$module_dir" "$service_name" "$http_port" || failed_services+=("$service_name")
    echo ""
  done

  echo "${GREEN}═══════════════════════════════════════════════════${NC}"
  if [ ${#failed_services[@]} -eq 0 ]; then
    echo "${GREEN}  ZYNC Backend is fully running!${NC}"
  else
    echo "${YELLOW}  ZYNC Backend running with failures: ${failed_services[*]}${NC}"
  fi
  echo "${GREEN}═══════════════════════════════════════════════════${NC}"
  echo ""
  echo "  Gateway:    ${CYAN}http://localhost:8080${NC}"
  echo "  Eureka:     ${CYAN}http://localhost:8761${NC}  (admin/admin)"
  echo "  Jaeger:     ${CYAN}http://localhost:16686${NC}"
  echo "  Prometheus: ${CYAN}http://localhost:9090${NC}"
  echo "  Grafana:    ${CYAN}http://localhost:3000${NC}   (admin/admin)"
  echo ""
  echo "  Logs:       ${CYAN}$LOG_DIR/${NC}"
  echo "  PIDs:       ${CYAN}$PID_DIR/${NC}"
  echo ""
}

cmd_start_infra() {
  print_banner
  ensure_dirs

  echo "${BOLD}── Infrastructure Only ──${NC}"
  start_colima
  start_docker_compose
  create_kafka_topics

  echo ""
  echo "${GREEN}Infrastructure is ready.${NC}"
  echo "  Redis:      ${CYAN}localhost:6379${NC}"
  echo "  Kafka:      ${CYAN}localhost:9092${NC}"
  echo "  Hazelcast:  ${CYAN}localhost:5701${NC}"
  echo "  Jaeger:     ${CYAN}http://localhost:16686${NC}"
  echo "  Prometheus: ${CYAN}http://localhost:9090${NC}"
  echo "  Grafana:    ${CYAN}http://localhost:3000${NC}"
  echo ""
}

cmd_start_services() {
  print_banner
  ensure_dirs

  echo "${BOLD}── Build ──${NC}"
  build_all
  download_otel_agent

  echo ""
  echo "${BOLD}── Services (in dependency order) ──${NC}"
  local -a failed_services=()
  for entry in "${SERVICES[@]}"; do
    local module_dir="${entry%%:*}"
    local rest="${entry#*:}"
    local service_name="${rest%%:*}"
    local http_port="${rest#*:}"
    start_service "$module_dir" "$service_name" "$http_port" || failed_services+=("$service_name")
    echo ""
  done

  if [ ${#failed_services[@]} -eq 0 ]; then
    echo "${GREEN}All services started successfully.${NC}"
  else
    echo "${YELLOW}Started with failures: ${failed_services[*]}${NC}"
  fi
  echo ""
}

cmd_stop() {
  print_banner

  echo "${BOLD}── Stopping Services (reverse dependency order) ──${NC}"
  local -a reversed=()
  for entry in "${SERVICES[@]}"; do
    reversed=("$entry" "${reversed[@]}")
  done

  for entry in "${reversed[@]}"; do
    local module_dir="${entry%%:*}"
    local rest="${entry#*:}"
    local service_name="${rest%%:*}"
    local http_port="${rest#*:}"
    stop_service "$module_dir" "$service_name" "$http_port"
  done

  echo ""
  echo "${BOLD}── Stopping Infrastructure ──${NC}"
  stop_docker_compose
  stop_colima
  echo ""
  echo "${GREEN}ZYNC Backend fully stopped.${NC}"
  echo ""
}

cmd_status() {
  print_banner
  echo "${BOLD}── Component Status ──${NC}"
  echo ""

  # Colima
  printf "  %-35s" "Colima"
  if colima status 2>&1 | grep -q "is running"; then
    echo "${GREEN}● running${NC}"
  else
    echo "${RED}○ stopped${NC}"
  fi

  # Docker Compose containers
  for container in zync-redis zync-kafka zync-hazelcast zync-jaeger zync-prometheus zync-grafana zync-nginx; do
    printf "  %-35s" "$container"
    if docker ps --format '{{.Names}}' 2>/dev/null | grep -q "^${container}$"; then
      echo "${GREEN}● running${NC}"
    else
      echo "${RED}○ stopped${NC}"
    fi
  done

  echo ""

  # Services
  for entry in "${SERVICES[@]}"; do
    local module_dir="${entry%%:*}"
    local rest="${entry#*:}"
    local service_name="${rest%%:*}"
    local http_port="${rest#*:}"
    local pid_file="$PID_DIR/${module_dir}.pid"

    printf "  %-35s" "$service_name (:$http_port)"
    if [ -f "$pid_file" ] && kill -0 "$(cat "$pid_file")" 2>/dev/null; then
      echo "${GREEN}● running${NC} (PID $(cat "$pid_file"))"
    elif lsof -i ":$http_port" -sTCP:LISTEN >/dev/null 2>&1; then
      echo "${YELLOW}● running${NC} (external)"
    else
      echo "${RED}○ stopped${NC}"
    fi
  done

  echo ""
}

# ────────────────────────────────────────────────────────────
#  Main
# ────────────────────────────────────────────────────────────

case "${1:-}" in
  --infra)    cmd_start_infra ;;
  --services) cmd_start_services ;;
  --stop)     cmd_stop ;;
  --status)   cmd_status ;;
  --help|-h)
    print_banner
    echo "Usage: $0 [option]"
    echo ""
    echo "  ${BOLD}(no option)${NC}    Start everything (infra + build + services)"
    echo "  ${BOLD}--infra${NC}        Start infrastructure only (Colima + Docker Compose)"
    echo "  ${BOLD}--services${NC}     Build + start services only (assumes infra running)"
    echo "  ${BOLD}--stop${NC}         Stop all services + Docker Compose + Colima"
    echo "  ${BOLD}--status${NC}       Show status of all components"
    echo "  ${BOLD}--help${NC}         Show this help"
    echo ""
    ;;
  *)          cmd_start_all ;;
esac

