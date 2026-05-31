#!/usr/bin/env bash
# ZYNC Phase 6 Checkpoint — Notification Service
#
# Flow:
#   1. Produce FRIEND_REQUEST_SENT to user.events (via Kafka container)
#   2. Produce NEW_DEVICE_LOGIN to auth.events
#   3. Wait for Notification Service to consume and save
#   4. GET /notifications on :8087 — verify both notifications saved
#   5. GET /notifications/unread-count — verify count > 0
#   6. Print Jaeger URL for trace verification
set -uo pipefail

NOTIF_BASE="http://localhost:8087"
TARGET_USER="cp6-user-$(date +%s)"
SOURCE_USER="cp6-sender-$(date +%s)"
TS=$(date +%s)
KAFKA_CONTAINER="zync-kafka"
KAFKA_BROKER="kafka:9092"

echo "=========================================="
echo "  ZYNC Phase 6 Checkpoint — Notification Service"
echo "=========================================="
echo ""
echo "  Target user ID : ${TARGET_USER}"
echo "  Source user ID : ${SOURCE_USER}"
echo ""

# ─── Step 1: Check notification service is up ───────────────────────────────
echo "▸ Step 1: Health check (GET ${NOTIF_BASE}/actuator/health)"
HEALTH_RESP=$(curl -s --noproxy localhost -o /dev/null -w "%{http_code}" "${NOTIF_BASE}/actuator/health" 2>/dev/null || echo "000")
if [ "$HEALTH_RESP" != "200" ]; then
  echo "  ✗ Notification service not reachable (HTTP ${HEALTH_RESP})"
  echo "    Start the service on port 8087 before running this checkpoint."
  exit 1
fi
echo "  ✓ Notification service is UP"
echo ""

# ─── Step 2: Produce FRIEND_REQUEST_SENT → user.events ─────────────────────
echo "▸ Step 2: Produce FRIEND_REQUEST_SENT to user.events"
FRIEND_PAYLOAD=$(cat <<EOF
{"eventType":"FRIEND_REQUEST_SENT","userId":"${SOURCE_USER}","username":"checkpoint_sender","targetUserId":"${TARGET_USER}","occurredAt":"$(date -u +%Y-%m-%dT%H:%M:%SZ)"}
EOF
)

docker exec -i "${KAFKA_CONTAINER}" \
  /opt/kafka/bin/kafka-console-producer.sh \
  --broker-list "${KAFKA_BROKER}" \
  --topic user.events \
  --property "key.separator=:" \
  --property "parse.key=true" <<< "${TARGET_USER}:${FRIEND_PAYLOAD}" 2>/dev/null

echo "  ✓ FRIEND_REQUEST_SENT produced (key=${TARGET_USER})"
echo ""

# ─── Step 3: Produce NEW_DEVICE_LOGIN → auth.events ────────────────────────
echo "▸ Step 3: Produce NEW_DEVICE_LOGIN to auth.events"
AUTH_PAYLOAD=$(cat <<EOF
{"eventType":"NEW_DEVICE_LOGIN","userId":"${TARGET_USER}","deviceName":"iPhone 16","platform":"iOS","occurredAt":"$(date -u +%Y-%m-%dT%H:%M:%SZ)"}
EOF
)

docker exec -i "${KAFKA_CONTAINER}" \
  /opt/kafka/bin/kafka-console-producer.sh \
  --broker-list "${KAFKA_BROKER}" \
  --topic auth.events \
  --property "key.separator=:" \
  --property "parse.key=true" <<< "${TARGET_USER}:${AUTH_PAYLOAD}" 2>/dev/null

echo "  ✓ NEW_DEVICE_LOGIN produced (key=${TARGET_USER})"
echo ""

# ─── Step 4: Wait for consumer to process ───────────────────────────────────
echo "▸ Step 4: Waiting 5s for Notification Service to consume events..."
sleep 5
echo "  ✓ Done waiting"
echo ""

# ─── Step 5: Fetch notifications ────────────────────────────────────────────
echo "▸ Step 5: GET ${NOTIF_BASE}/notifications (X-User-ID: ${TARGET_USER})"
NOTIF_RESP=$(curl -s --noproxy localhost -w "\n%{http_code}" \
  -H "X-User-ID: ${TARGET_USER}" \
  "${NOTIF_BASE}/notifications" 2>/dev/null)

NOTIF_HTTP=$(echo "$NOTIF_RESP" | tail -1)
NOTIF_BODY=$(echo "$NOTIF_RESP" | sed '$d')

echo "  HTTP: ${NOTIF_HTTP}"
echo "  Response:"
echo "${NOTIF_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${NOTIF_BODY}"

if [ "$NOTIF_HTTP" != "200" ]; then
  echo ""
  echo "  ✗ GET /notifications failed (HTTP ${NOTIF_HTTP})"
  exit 1
fi

NOTIF_COUNT=$(echo "$NOTIF_BODY" | python3 -c "
import sys, json
d = json.load(sys.stdin)
items = d.get('data', [])
print(len(items))
" 2>/dev/null || echo "0")

echo ""
if [ "$NOTIF_COUNT" -ge 2 ]; then
  echo "  ✓ ${NOTIF_COUNT} notifications saved — both events consumed"
elif [ "$NOTIF_COUNT" -ge 1 ]; then
  echo "  ~ ${NOTIF_COUNT} notification(s) saved (expected 2 — check service logs)"
else
  echo "  ✗ No notifications found — consumer may not be running or DB write failed"
  exit 1
fi
echo ""

# ─── Step 6: Unread count ───────────────────────────────────────────────────
echo "▸ Step 6: GET ${NOTIF_BASE}/notifications/unread-count"
COUNT_RESP=$(curl -s --noproxy localhost -w "\n%{http_code}" \
  -H "X-User-ID: ${TARGET_USER}" \
  "${NOTIF_BASE}/notifications/unread-count" 2>/dev/null)

COUNT_HTTP=$(echo "$COUNT_RESP" | tail -1)
COUNT_BODY=$(echo "$COUNT_RESP" | sed '$d')
UNREAD=$(echo "$COUNT_BODY" | python3 -c "
import sys, json
d = json.load(sys.stdin)
print(d.get('data', {}).get('unreadCount', 0))
" 2>/dev/null || echo "?")

echo "  HTTP: ${COUNT_HTTP}"
echo "  Unread count: ${UNREAD}"
if [ "$COUNT_HTTP" = "200" ] && [ "$UNREAD" != "0" ] && [ "$UNREAD" != "?" ]; then
  echo "  ✓ Unread count correct"
else
  echo "  ~ Unexpected unread count — check service logs"
fi
echo ""

# ─── Step 7: Mark as read ───────────────────────────────────────────────────
echo "▸ Step 7: PATCH ${NOTIF_BASE}/notifications/read"
READ_RESP=$(curl -s --noproxy localhost -o /dev/null -w "%{http_code}" -X PATCH \
  -H "X-User-ID: ${TARGET_USER}" \
  "${NOTIF_BASE}/notifications/read" 2>/dev/null)
echo "  HTTP: ${READ_RESP}"
if [ "$READ_RESP" = "200" ]; then
  echo "  ✓ Marked all as read"
fi
echo ""

# ─── Summary ────────────────────────────────────────────────────────────────
echo "=========================================="
echo "  Checkpoint Summary"
echo "=========================================="
echo "  1. Health check:          HTTP ${HEALTH_RESP}"
echo "  2. FRIEND_REQUEST_SENT:   produced to user.events"
echo "  3. NEW_DEVICE_LOGIN:      produced to auth.events"
echo "  4. Notifications saved:   ${NOTIF_COUNT} (expected ≥ 2)"
echo "  5. Unread count:          ${UNREAD}"
echo "  6. Mark read:             HTTP ${READ_RESP}"
echo ""
echo "  Trace verification:"
echo "  Open Jaeger UI → http://localhost:16686"
echo "  Search service: zync-notification-service"
echo "  Look for traces linked to the Kafka consumer operations"
echo "  Spans should show: kafka-consume → DB INSERT (notification saved)"
echo "=========================================="
