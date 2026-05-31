// Shared environment for ZYNC k6 load tests.
// Override anything here via -e KEY=VALUE on the k6 CLI.

export const AUTH          = __ENV.AUTH          || 'http://localhost:8081';
export const MOVIE         = __ENV.MOVIE         || 'http://localhost:8083';
export const STREAMING     = __ENV.STREAMING     || 'http://localhost:8084';
export const WATCHPARTY    = __ENV.WATCHPARTY    || 'http://localhost:8085';
export const CHAT          = __ENV.CHAT          || 'http://localhost:8086';
export const NOTIFICATIONS = __ENV.NOTIFICATIONS || 'http://localhost:8087';

// Seeded by infra/supabase/e2e-fixtures.sql — same fixture the E2E suite uses.
export const MOVIE_ID = __ENV.MOVIE_ID || 'mov_e2e_test_movie';