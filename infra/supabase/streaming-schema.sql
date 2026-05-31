-- ╔══════════════════════════════════════════════════════════════════╗
-- ║  ZYNC — Streaming Service Schema                               ║
-- ║  Run in Supabase SQL Editor after init-schemas.sql             ║
-- ║  Schema: zync_streaming                                        ║
-- ╚══════════════════════════════════════════════════════════════════╝

SET search_path TO zync_streaming;

-- ─── stream_tokens ────────────────────────────────────────────────
-- Persisted audit log of issued stream tokens.
-- Hot-path validation uses Redis (TTL-keyed). This table is for audit only.
CREATE TABLE IF NOT EXISTS stream_tokens (
    token_id     VARCHAR(64)  PRIMARY KEY,
    user_id      VARCHAR(64)  NOT NULL,
    movie_id     VARCHAR(64)  NOT NULL,
    party_id     VARCHAR(64),                            -- NULL for non-party streams
    tier         VARCHAR(20)  NOT NULL DEFAULT 'FREE',   -- FREE | PREMIUM
    expires_at   TIMESTAMPTZ  NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    is_revoked   BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_stream_tokens_user_id   ON stream_tokens(user_id);
CREATE INDEX IF NOT EXISTS idx_stream_tokens_movie_id  ON stream_tokens(movie_id);
CREATE INDEX IF NOT EXISTS idx_stream_tokens_expires_at ON stream_tokens(expires_at);

-- ─── watch_progress ───────────────────────────────────────────────
-- Tracks per-user resume position for each movie.
-- Updated every 30s by the client via PATCH /stream/:movieId/progress.
CREATE TABLE IF NOT EXISTS watch_progress (
    id               BIGSERIAL    PRIMARY KEY,
    user_id          VARCHAR(64)  NOT NULL,
    movie_id         VARCHAR(64)  NOT NULL,
    progress_secs    INTEGER      NOT NULL DEFAULT 0,
    duration_secs    INTEGER      NOT NULL DEFAULT 0,
    completed        BOOLEAN      NOT NULL DEFAULT FALSE,
    completed_at     TIMESTAMPTZ,
    last_watched_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_watch_progress UNIQUE (user_id, movie_id)
);

CREATE INDEX IF NOT EXISTS idx_watch_progress_user_id  ON watch_progress(user_id);
CREATE INDEX IF NOT EXISTS idx_watch_progress_movie_id ON watch_progress(movie_id);