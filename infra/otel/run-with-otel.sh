#!/usr/bin/env bash
# ╔══════════════════════════════════════════════════════════════════╗
# ║  ZYNC — Run a service with OpenTelemetry Java Agent             ║
# ║                                                                  ║
# ║  Usage:                                                          ║
# ║    ./infra/otel/run-with-otel.sh authservice                    ║
# ║    ./infra/otel/run-with-otel.sh userservice                    ║
# ║    ./infra/otel/run-with-otel.sh zync-gateway                   ║
# ╚══════════════════════════════════════════════════════════════════╝

set -euo pipefail

SERVICE=${1:?"Usage: $0 <service-module-name>"}
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
AGENT_JAR="$SCRIPT_DIR/opentelemetry-javaagent.jar"
OTEL_CONFIG="$SCRIPT_DIR/otel.properties"

# ── Download agent if not present ──
if [ ! -f "$AGENT_JAR" ]; then
  echo "⬇️  Downloading OpenTelemetry Java Agent..."
  curl -L -o "$AGENT_JAR" \
    https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/latest/download/opentelemetry-javaagent.jar
  echo "✅ Agent downloaded to $AGENT_JAR"
fi

# ── Map module name to service name ──
case "$SERVICE" in
  authservice)       OTEL_NAME="zync-auth-service" ;;
  userservice)       OTEL_NAME="zync-user-service" ;;
  chatservice)       OTEL_NAME="zync-chat-service" ;;
  movieservice)      OTEL_NAME="zync-movie-service" ;;
  streamingservice)  OTEL_NAME="zync-streaming-service" ;;
  watchpartyservice) OTEL_NAME="zync-watchparty-service" ;;
  notificationandcacheservice) OTEL_NAME="zync-notification-service" ;;
  zync-gateway)      OTEL_NAME="zync-gateway" ;;
  zync-eureka)       OTEL_NAME="zync-eureka" ;;
  *)                 OTEL_NAME="$SERVICE" ;;
esac

echo "═══════════════════════════════════════════"
echo "  Starting $SERVICE with OpenTelemetry"
echo "  Service name: $OTEL_NAME"
echo "  Traces → Jaeger: http://localhost:16686"
echo "═══════════════════════════════════════════"

cd "$PROJECT_ROOT/$SERVICE"
../mvnw spring-boot:run \
  -Dspring-boot.run.jvmArguments="\
    -javaagent:$AGENT_JAR \
    -Dotel.javaagent.configuration-file=$OTEL_CONFIG \
    -Dotel.service.name=$OTEL_NAME"

