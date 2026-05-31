# ╔══════════════════════════════════════════════════════════════════╗
# ║  ZYNC — Redis Key Namespace Reference                          ║
# ║  All services MUST use these prefixes to avoid key collisions   ║
# ╚══════════════════════════════════════════════════════════════════╝

## Key Naming Convention

```
{domain}:{entity}:{identifier}[:{sub-field}]
```

All keys are `String`-typed unless noted. TTLs are enforced at write time.

---

## Auth Service (prefix: `auth:`)

| Key Pattern | Type | TTL | Description |
|---|---|---|---|
| `auth:otp:{email}` | String (6-digit code) | 5 min | Email OTP for registration/password reset |
| `auth:otp:attempts:{email}` | String (counter) | 15 min | OTP verification attempt counter (max 5) |
| `auth:refresh:{userId}:{deviceId}` | String (token hash) | 7 days | Refresh token reference for fast revocation |
| `auth:blacklist:{jti}` | String ("1") | = token remaining TTL | Blacklisted JWT IDs (logout/revoke) |

---

## Gateway (prefix: `rl:`)

| Key Pattern | Type | TTL | Description |
|---|---|---|---|
| `rl:user:{userId}` | String (token bucket) | Managed by Spring Gateway rate limiter | Per-user rate limit counter |
| `rl:ip:{ipAddress}` | String (token bucket) | Managed by Spring Gateway rate limiter | Per-IP rate limit counter (unauthenticated) |

---

## Streaming Service (prefix: `stream:`)

| Key Pattern | Type | TTL | Description |
|---|---|---|---|
| `stream:token:{tokenId}` | Hash {userId, movieId, issuedAt, expiresAt} | 4 hours | Active stream token for DRM-like validation |
| `stream:active:{userId}` | Set (movieIds) | 4 hours | Currently active streams per user (max 3 concurrent) |
| `stream:progress:{userId}:{movieId}` | Hash {position, updatedAt} | 90 days | Watch progress (last known position in seconds) |

---

## Watch Party Service (prefix: `party:`)

| Key Pattern | Type | TTL | Description |
|---|---|---|---|
| `party:{partyId}:state` | Hash {movieId, status, position, playing, hostId, updatedAt} | 6 hours | Real-time party playback state |
| `party:{partyId}:members` | Set (userIds) | 6 hours | Currently connected members |
| `party:{partyId}:lock` | String ("1") | 500 ms | Distributed lock for state mutation (SETNX) |
| `party:{partyId}:chat` | List (last 100 messages JSON) | 6 hours | In-room chat buffer (trim to 100) |

---

## Chat Service (prefix: `chat:`)

| Key Pattern | Type | TTL | Description |
|---|---|---|---|
| `chat:typing:{conversationId}` | Set (userIds) | 5 sec per entry | Users currently typing in a conversation |
| `chat:presence:{userId}` | Hash {status, lastSeen} | 5 min | User online/offline presence |
| `chat:unread:{userId}:{conversationId}` | String (counter) | None (cleared on read) | Unread message count per conversation |

---

## Notification Service (prefix: `notif:`)

| Key Pattern | Type | TTL | Description |
|---|---|---|---|
| `notif:prefs:{userId}` | Hash {email, push, inApp, quietStart, quietEnd} | 24 hours | Cached notification preferences |
| `notif:dedup:{userId}:{eventType}:{entityId}` | String ("1") | 1 hour | Deduplication guard (prevent duplicate notifications) |

---

## Movie Service (Hazelcast, not Redis)

Movie metadata is cached in Hazelcast (`movie-cache` map, 30 min TTL), **not Redis**.
This avoids Redis becoming a bottleneck for high-read movie catalog queries.

---

## Operational Notes

1. **All TTLs are mandatory** — no key should be written without `EX` or `PX`.
2. **Key scans in production** — use `SCAN` with pattern, never `KEYS *`.
3. **Memory policy** — Redis is configured with `allkeys-lru` (256MB max in dev).
4. **Monitoring** — track `used_memory`, `evicted_keys`, `keyspace_hits/misses` in Grafana.

