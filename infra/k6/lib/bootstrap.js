// Shared bootstrap helpers — run in k6 setup() before VUs start hitting endpoints.
// Keep these out of the default function so they don't count toward iteration metrics.

import http from 'k6/http';
import { check, fail } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';
import { AUTH, CHAT, WATCHPARTY, MOVIE_ID } from './env.js';

const JSON_HEADERS = { 'Content-Type': 'application/json' };

function randSuffix() {
  return uuidv4().replace(/-/g, '').substring(0, 10);
}

// Register a single user and return { userId, jwt }. Throws on failure.
export function registerUser(tag) {
  const suffix = randSuffix();
  const username = `lt_${tag}_${suffix}`;
  const body = JSON.stringify({
    username,
    email:       `lt_${tag}_${suffix}@zync.test`,
    password:    'LoadTest123!',
    displayName: `LoadTest ${tag} ${suffix}`,
    deviceName:  'k6',
    platform:    'WEB',
  });
  const res = http.post(`${AUTH}/auth/register`, body, {
    headers: { ...JSON_HEADERS, 'X-Device-ID': `k6-${tag}-${suffix}` },
    tags: { phase: 'setup' },
  });
  if (res.status !== 201) {
    fail(`registerUser(${tag}) → status=${res.status} body=${res.body}`);
  }
  const data = res.json('data');
  return { userId: data.user.id, jwt: data.accessToken, username };
}

// Create a ONE_TO_ONE conversation between A and B as user A. Returns convId.
export function createDM(userA, userB) {
  const res = http.post(`${CHAT}/conversations`,
    JSON.stringify({ type: 'ONE_TO_ONE', memberIds: [userB.userId] }),
    {
      headers: { ...JSON_HEADERS, 'Authorization': `Bearer ${userA.jwt}` },
      tags: { phase: 'setup' },
    });
  if (res.status !== 201) {
    fail(`createDM → status=${res.status} body=${res.body}`);
  }
  return res.json('data.id');
}

// Create a watch party with given maxMembers. Returns partyId.
export function createParty(host, maxMembers) {
  const res = http.post(`${WATCHPARTY}/party`,
    JSON.stringify({ movieId: MOVIE_ID, maxMembers }),
    {
      headers: {
        ...JSON_HEADERS,
        'Authorization': `Bearer ${host.jwt}`,
        'X-User-ID':     host.userId,
      },
      tags: { phase: 'setup' },
    });
  if (res.status !== 201) {
    fail(`createParty → status=${res.status} body=${res.body}`);
  }
  return res.json('data.partyId');
}