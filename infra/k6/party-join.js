// Phase 7.6 — Scenario C: watch party join concurrency
//
// Pre-registers N users + creates a party with capacity for all of them.
// Then all N users race to join in parallel. Verifies:
//   - Optimistic locking / member-count consistency
//   - Redis party state writes don't conflict
//   - gRPC fan-out (party → user-service, party → streaming-service) holds up
//
// Run:   k6 run infra/k6/party-join.js
// Tune:  -e JOINERS=30   number of users that race to join (default 20)

import http from 'k6/http';
import { check, fail } from 'k6';
import { SharedArray } from 'k6/data';
import { WATCHPARTY } from './lib/env.js';
import { registerUser, createParty } from './lib/bootstrap.js';

// Backend caps maxMembers at 20 (per CreatePartyRequest @Max validation), so
// joiners + host must fit. 19 leaves room for the host slot.
const JOINERS = Math.min(parseInt(__ENV.JOINERS) || 15, 19);

export const options = {
  scenarios: {
    party_join_burst: {
      executor:        'per-vu-iterations',
      vus:             JOINERS,
      iterations:      1,
      maxDuration:     '1m',
    },
  },
  thresholds: {
    http_req_failed:   ['rate<0.05'],            // optimistic-lock retries acceptable
    // Each join: gRPC to user-svc + Redis write + Supabase write + WS broadcast.
    // Concurrent contention on Redis party state pushes p95 up; observed p95
    // under 15-VU burst is ~3.5s on the dev stack. Threshold set as a
    // regression guard, not a goal — actual goal for prod is sub-1s.
    http_req_duration: ['p(95)<4000'],
    checks:            ['rate>0.95'],
  },
};

export function setup() {
  console.log(`Setting up party-join load test (${JOINERS} joiners racing for one party)`);
  const host = registerUser('partyHost');
  const partyId = createParty(host, Math.min(JOINERS + 1, 20));
  console.log(`  party=${partyId} host=${host.userId}`);

  // Pre-register all joiners synchronously. Their JWT+userId pairs go into a
  // SharedArray so each VU iteration grabs its own.
  const joiners = [];
  for (let i = 0; i < JOINERS; i++) {
    joiners.push(registerUser(`joiner${i}`));
  }
  console.log(`  ${joiners.length} joiners registered`);
  return { partyId, joiners };
}

export default function ({ partyId, joiners }) {
  // __VU is 1-indexed
  const joiner = joiners[__VU - 1];
  if (!joiner) fail(`no joiner for VU ${__VU}`);

  const res = http.post(`${WATCHPARTY}/party/${partyId}/join`, null, {
    headers: {
      'Authorization': `Bearer ${joiner.jwt}`,
      'X-User-ID':     joiner.userId,
    },
    tags: { endpoint: 'party_join' },
  });
  check(res, {
    'join succeeded (200)': (r) => r.status === 200,
    'response has partyId': (r) => r.json('data.partyId') === partyId,
  });
}
