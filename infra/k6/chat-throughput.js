// Phase 7.6 — Scenario B: chat message throughput
//
// Each iteration sends a TEXT message into a pre-created DM conversation.
// Exercises the dual-write hot path:
//   - PostgreSQL save (zync_chat.messages)
//   - Astra Cassandra save via afterCommit hook (zync_chat.chat_messages)
//   - Kafka publish to chat.messages
//   - WebSocket broadcast (no live subscribers, so just bus traffic)
//
// Run:   k6 run infra/k6/chat-throughput.js
// Tune:  -e RPS=30  -e DURATION=3m

import http from 'k6/http';
import { check } from 'k6';
import { CHAT } from './lib/env.js';
import { registerUser, createDM } from './lib/bootstrap.js';

// Default RPS calibrated for the dev stack — dual-write to Supabase + Astra
// puts ~3 cloud round-trips on the critical path. Real production capacity
// will be 5-10× higher with the DBs in the same region.
const TARGET_RPS = parseInt(__ENV.RPS) || 4;
const DURATION   = __ENV.DURATION       || '1m';

export const options = {
  scenarios: {
    chat_message_send: {
      executor:     'ramping-arrival-rate',
      startRate:    Math.max(1, Math.floor(TARGET_RPS / 4)),
      timeUnit:     '1s',
      preAllocatedVUs: 20,
      maxVUs:       80,
      stages: [
        { target: TARGET_RPS, duration: '30s' },
        { target: TARGET_RPS, duration: DURATION },
        { target: 0,          duration: '15s' },
      ],
    },
  },
  thresholds: {
    http_req_failed:   ['rate<0.02'],
    // sendMessage does: load member (Supabase RT) + save message (Supabase RT) +
    // update conversation (Supabase RT) + dual-write to Astra. Cloud DB RTTs
    // dominate — each Supabase call is ~100ms. p95<1000ms is realistic here.
    http_req_duration: ['p(95)<1000', 'p(99)<2500'],
    checks:            ['rate>0.98'],
  },
};

export function setup() {
  console.log(`Setting up chat-throughput load test (target=${TARGET_RPS} RPS for ${DURATION})`);
  const sender    = registerUser('chatA');
  const recipient = registerUser('chatB');
  const convId    = createDM(sender, recipient);
  console.log(`  conv=${convId} sender=${sender.userId} recipient=${recipient.userId}`);
  return { jwt: sender.jwt, convId };
}

export default function ({ jwt, convId }) {
  const res = http.post(
    `${CHAT}/conversations/${convId}/messages`,
    JSON.stringify({
      type:    'TEXT',
      content: `load-test message @ ${Date.now()}`,
    }),
    {
      headers: {
        'Content-Type':  'application/json',
        'Authorization': `Bearer ${jwt}`,
      },
      tags: { endpoint: 'chat_send' },
    });
  check(res, {
    'status 200 or 201': (r) => r.status === 200 || r.status === 201,
    'message id returned': (r) => r.json('data.id')?.startsWith('msg_'),
  });
}
