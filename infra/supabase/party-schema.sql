-- ╔══════════════════════════════════════════════════════════════════╗
-- ║  ZYNC — Watch Party Service Schema                             ║
-- ║  Run in Supabase SQL Editor after init-schemas.sql             ║
-- ║  Schema: zync_party                                            ║
-- ╚══════════════════════════════════════════════════════════════════╝

-- ── Watch Party Rooms ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS zync_party.watch_parties (
    party_id             VARCHAR(36)  PRIMARY KEY,           -- prt_ + 32 hex
    movie_id             VARCHAR(36)  NOT NULL,
    host_user_id         VARCHAR(36)  NOT NULL,
    status               VARCHAR(20)  NOT NULL DEFAULT 'WAITING', -- WAITING | PLAYING | PAUSED | ENDED
    max_members          INT          NOT NULL DEFAULT 10,
    current_position_secs BIGINT      NOT NULL DEFAULT 0,    -- last known playback position
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at           TIMESTAMPTZ  NOT NULL,              -- auto-end after TTL (default 6h)
    ended_at             TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_wp_host     ON zync_party.watch_parties (host_user_id);
CREATE INDEX IF NOT EXISTS idx_wp_status   ON zync_party.watch_parties (status);
CREATE INDEX IF NOT EXISTS idx_wp_expires  ON zync_party.watch_parties (expires_at) WHERE status <> 'ENDED';

-- ── Party Members ─────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS zync_party.party_members (
    id         BIGSERIAL    PRIMARY KEY,
    party_id   VARCHAR(36)  NOT NULL REFERENCES zync_party.watch_parties (party_id) ON DELETE CASCADE,
    user_id    VARCHAR(36)  NOT NULL,
    joined_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    left_at    TIMESTAMPTZ,
    is_active  BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_party_member UNIQUE (party_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_pm_party_active ON zync_party.party_members (party_id, is_active);
CREATE INDEX IF NOT EXISTS idx_pm_user         ON zync_party.party_members (user_id);
