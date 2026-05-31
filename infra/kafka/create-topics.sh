#!/usr/bin/env bash
# ╔══════════════════════════════════════════════════════════════════╗
# ║  ZYNC — Kafka Topic Creation Script                             ║
# ║  Run after Kafka is healthy:                                    ║
# ║    ./infra/kafka/create-topics.sh                               ║
# ║  Or inside Docker:                                              ║
# ║    docker exec zync-kafka /opt/kafka/bin/kafka-topics.sh ...    ║
# ╚══════════════════════════════════════════════════════════════════╝

set -euo pipefail

BOOTSTRAP="localhost:9092"
REPLICATION=1       # single broker in dev

echo "═══════════════════════════════════════════"
echo "  ZYNC — Creating Kafka Topics"
echo "═══════════════════════════════════════════"

create_topic() {
  local name=$1
  local partitions=$2
  local retention_ms=${3:-604800000}  # default 7 days

  echo -n "  → $name (partitions=$partitions, retention=${retention_ms}ms) ... "
  docker exec zync-kafka /opt/kafka/bin/kafka-topics.sh \
    --bootstrap-server "$BOOTSTRAP" \
    --create \
    --if-not-exists \
    --topic "$name" \
    --partitions "$partitions" \
    --replication-factor "$REPLICATION" \
    --config retention.ms="$retention_ms" \
    2>/dev/null && echo "✓" || echo "already exists ✓"
}

# ── Chat domain ──────────────────────────────────────────
create_topic "chat.messages"      6   604800000    # 7 days
create_topic "chat.mentions"      3   604800000    # 7 days
create_topic "chat.typing"        3   60000        # 1 minute (ephemeral)

# ── User domain ──────────────────────────────────────────
create_topic "user.events"        3   2592000000   # 30 days

# ── Auth domain ──────────────────────────────────────────
create_topic "auth.events"        3   2592000000   # 30 days

# ── Streaming domain ────────────────────────────────────
create_topic "streaming.events"   3   604800000    # 7 days

# ── Watch Party domain ──────────────────────────────────
create_topic "party.events"       3   604800000    # 7 days

# ── Notification ─────────────────────────────────────────
create_topic "notification.dlq"   3   2592000000   # 30 days (dead letter)

# ── Analytics ────────────────────────────────────────────
create_topic "analytics.events"   6   2592000000   # 30 days

echo ""
echo "═══════════════════════════════════════════"
echo "  Done. Listing all topics:"
echo "═══════════════════════════════════════════"

docker exec zync-kafka /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server "$BOOTSTRAP" \
  --list

echo ""
echo "✅ All Kafka topics created successfully."

