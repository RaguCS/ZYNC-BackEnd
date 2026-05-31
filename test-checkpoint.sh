#!/usr/bin/env bash
# ZYNC Phase 2 Checkpoint Test
# Full auth flow: register → login → JWT → fetch profile → send chat message
set -euo pipefail

BASE="http://localhost:8080"
TS=$(date +%s)
USERNAME="cptest_${TS}"
EMAIL="cptest_${TS}@zync.dev"
DEVICE_ID="dev_cp_${TS}"

echo "=========================================="
echo "  ZYNC Phase 2 Checkpoint Test"
echo "=========================================="
echo ""

# ─── Step 1: Register ───
echo "▸ Step 1: Register user (${USERNAME})"
REGISTER_RESP=$(curl -s -w "\n%{http_code}" -X POST "${BASE}/auth/register" \
  -H "Content-Type: application/json" \
  -H "X-Device-ID: ${DEVICE_ID}" \
  -H "X-Request-ID: req_reg_${TS}" \
  -H "Accept-Version: v1" \
  -d "{\"username\":\"${USERNAME}\",\"email\":\"${EMAIL}\",\"password\":\"TestPass1234\",\"displayName\":\"CP Test User\",\"deviceName\":\"TestMac\",\"platform\":\"WEB\"}")

REG_HTTP=$(echo "$REGISTER_RESP" | tail -1)
REG_BODY=$(echo "$REGISTER_RESP" | sed '$d')
echo "  HTTP: ${REG_HTTP}"
echo "  Response: ${REG_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${REG_BODY}"

if [ "$REG_HTTP" != "201" ]; then
  echo "  ✗ Registration failed (expected 201, got ${REG_HTTP})"
  exit 1
fi
echo "  ✓ Registration successful"
echo ""

# Extract tokens
ACCESS_TOKEN=$(echo "$REG_BODY" | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['accessToken'])")
REFRESH_TOKEN=$(echo "$REG_BODY" | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['refreshToken'])")
USER_ID=$(echo "$REG_BODY" | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['user']['id'])")
echo "  User ID: ${USER_ID}"
echo "  Access Token: ${ACCESS_TOKEN:0:50}..."
echo ""

# ─── Step 2: Login ───
echo "▸ Step 2: Login"
LOGIN_RESP=$(curl -s -w "\n%{http_code}" -X POST "${BASE}/auth/login" \
  -H "Content-Type: application/json" \
  -H "X-Device-ID: ${DEVICE_ID}" \
  -H "X-Request-ID: req_login_${TS}" \
  -H "Accept-Version: v1" \
  -d "{\"email\":\"${EMAIL}\",\"password\":\"TestPass1234\",\"deviceName\":\"TestMac\",\"platform\":\"WEB\"}")

LOGIN_HTTP=$(echo "$LOGIN_RESP" | tail -1)
LOGIN_BODY=$(echo "$LOGIN_RESP" | sed '$d')
echo "  HTTP: ${LOGIN_HTTP}"

if [ "$LOGIN_HTTP" != "200" ]; then
  echo "  ✗ Login failed"
  echo "  ${LOGIN_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${LOGIN_BODY}"
  exit 1
fi

ACCESS_TOKEN=$(echo "$LOGIN_BODY" | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['accessToken'])")
echo "  ✓ Login successful, new access token obtained"
echo ""

# ─── Step 3: Fetch Profile (Gateway → User Service) ───
echo "▸ Step 3: Fetch user profile (GET /users/me)"
PROFILE_RESP=$(curl -s -w "\n%{http_code}" -X GET "${BASE}/users/me" \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" \
  -H "X-Device-ID: ${DEVICE_ID}" \
  -H "X-Request-ID: req_profile_${TS}" \
  -H "Accept-Version: v1")

PROFILE_HTTP=$(echo "$PROFILE_RESP" | tail -1)
PROFILE_BODY=$(echo "$PROFILE_RESP" | sed '$d')
echo "  HTTP: ${PROFILE_HTTP}"
echo "  Response:"
echo "  ${PROFILE_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${PROFILE_BODY}"

if [ "$PROFILE_HTTP" != "200" ]; then
  echo "  ✗ Profile fetch failed"
  exit 1
fi
echo "  ✓ Profile fetched successfully (Auth→gRPC→User worked)"
echo ""

# ─── Step 4: Create Conversation (Gateway → Chat Service) ───
echo "▸ Step 4: Create conversation (POST /conversations)"
CONV_RESP=$(curl -s -w "\n%{http_code}" -X POST "${BASE}/conversations" \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "X-Device-ID: ${DEVICE_ID}" \
  -H "X-Request-ID: req_conv_${TS}" \
  -H "Accept-Version: v1" \
  -d "{\"type\":\"DIRECT\",\"memberIds\":[\"${USER_ID}\"]}")

CONV_HTTP=$(echo "$CONV_RESP" | tail -1)
CONV_BODY=$(echo "$CONV_RESP" | sed '$d')
echo "  HTTP: ${CONV_HTTP}"
echo "  Response:"
echo "  ${CONV_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${CONV_BODY}"

if [ "$CONV_HTTP" != "200" ] && [ "$CONV_HTTP" != "201" ]; then
  echo "  ✗ Conversation creation failed (HTTP ${CONV_HTTP})"
  echo "  Continuing anyway to test message send..."
  CONV_ID="conv_test_${TS}"
else
  CONV_ID=$(echo "$CONV_BODY" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d.get('data',{}).get('id','') or d.get('data',{}).get('conversationId',''))" 2>/dev/null || echo "conv_test_${TS}")
  echo "  ✓ Conversation created: ${CONV_ID}"
fi
echo ""

# ─── Step 5: Send Message (Gateway → Chat Service) ───
echo "▸ Step 5: Send chat message (POST /conversations/${CONV_ID}/messages)"
MSG_RESP=$(curl -s -w "\n%{http_code}" -X POST "${BASE}/conversations/${CONV_ID}/messages" \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" \
  -H "Content-Type: application/json" \
  -H "X-Device-ID: ${DEVICE_ID}" \
  -H "X-Request-ID: req_msg_${TS}" \
  -H "Accept-Version: v1" \
  -d "{\"content\":\"Hello from checkpoint test at ${TS}\",\"type\":\"TEXT\"}")

MSG_HTTP=$(echo "$MSG_RESP" | tail -1)
MSG_BODY=$(echo "$MSG_RESP" | sed '$d')
echo "  HTTP: ${MSG_HTTP}"
echo "  Response:"
echo "  ${MSG_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${MSG_BODY}"
echo ""

# ─── Step 6: Refresh Token ───
echo "▸ Step 6: Refresh token (POST /auth/refresh)"
REFRESH_RESP=$(curl -s -w "\n%{http_code}" -X POST "${BASE}/auth/refresh" \
  -H "Content-Type: application/json" \
  -H "X-Request-ID: req_refresh_${TS}" \
  -H "Accept-Version: v1" \
  -d "{\"refreshToken\":\"${REFRESH_TOKEN}\"}")

REFRESH_HTTP=$(echo "$REFRESH_RESP" | tail -1)
REFRESH_BODY=$(echo "$REFRESH_RESP" | sed '$d')
echo "  HTTP: ${REFRESH_HTTP}"
if [ "$REFRESH_HTTP" = "200" ]; then
  echo "  ✓ Token refresh successful"
else
  echo "  Response:"
  echo "  ${REFRESH_BODY}" | python3 -m json.tool 2>/dev/null || echo "  ${REFRESH_BODY}"
fi
echo ""

# ─── Summary ───
echo "=========================================="
echo "  Checkpoint Summary"
echo "=========================================="
echo "  1. Register:       HTTP ${REG_HTTP}"
echo "  2. Login:          HTTP ${LOGIN_HTTP}"
echo "  3. Fetch Profile:  HTTP ${PROFILE_HTTP}"
echo "  4. Create Conv:    HTTP ${CONV_HTTP}"
echo "  5. Send Message:   HTTP ${MSG_HTTP}"
echo "  6. Refresh Token:  HTTP ${REFRESH_HTTP}"
echo ""
echo "  Jaeger UI: http://localhost:16686"
echo "  Search by service: zync-auth-service, zync-user-service, zync-chat-service"
echo "=========================================="

