// Phase 7.6 — Scenario A: streaming token issuance throughput
//
// Each iteration calls POST /stream/{movieId}/token. This hits:
//   - Redis (writes the stk_* token with 4h TTL)
//   - PostgreSQL (audit row in zync_streaming.stream_tokens)
//   - gRPC to Movie Service (verifies movie is ACTIVE)
//
// Run:    k6 run infra/k6/stream-token.js
// Tune:   -e RPS=50   to change target RPS (default 20)
//         -e DURATION=3m

import http from 'k6/http';
import { check, sleep } from 'k6';
import { STREAMING, MOVIE_ID } from './lib/env.js';
import { registerUser } from './lib/bootstrap.js';

// Default RPS is calibrated for the dev stack (cloud Supabase RTT bounds it).
// Bump up via -e RPS=... once you move the DB closer or scale up.
const TARGET_RPS = parseInt(__ENV.RPS) || 8;
const DURATION   = __ENV.DURATION       || '1m';

export const options = {
  scenarios: {
    stream_token_issuance: {
      executor:     'ramping-arrival-rate',
      startRate:    Math.max(1, Math.floor(TARGET_RPS / 4)),
      timeUnit:     '1s',
      preAllocatedVUs: 20,
      maxVUs:       100,
      stages: [
        { target: TARGET_RPS, duration: '30s' },     // ramp up
        { target: TARGET_RPS, duration: DURATION },  // sustain
        { target: 0,          duration: '15s' },     // ramp down
      ],
    },
  },
  thresholds: {
    http_req_failed:   ['rate<0.01'],            // <1% errors
    // Each call does a Supabase round-trip (audit insert into stream_tokens),
    // which dominates latency — local optimal here is bounded by ~250ms RTT.
    http_req_duration: ['p(95)<500', 'p(99)<1500'],
    checks:            ['rate>0.99'],
  },
};

export function setup() {
  console.log(`Setting up stream-token load test (target=${TARGET_RPS} RPS for ${DURATION})`);
  const user = registerUser('streamA');
  console.log(`  registered ${user.username} (${user.userId})`);
  return user;
}

export default function (user) {
  const res = http.post(`${STREAMING}/stream/${MOVIE_ID}/token`, null, {
    headers: {
      'Authorization': `Bearer ${user.jwt}`,
      'X-User-ID':     user.userId,
      'X-User-Tier':   'FREE',
    },
    tags: { endpoint: 'stream_token' },
  });
  check(res, {
    'status is 200':        (r) => r.status === 200,
    'streamToken returned': (r) => r.status === 200 && r.json('data.streamToken')?.startsWith('stk_'),
  });
}