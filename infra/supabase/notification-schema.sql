-- ── Notification Service schema ──────────────────────────────────────────────
-- Run once in Supabase SQL Editor after init-schemas.sql has been executed.
-- Schema: zync_notification

SET search_path TO zync_notification;

-- ── notifications ─────────────────────────────────────────────────────────────
-- One row per in-app notification delivered to a user.
CREATE TABLE IF NOT EXISTS notifications (
    id                  BIGSERIAL       PRIMARY KEY,
    user_id             VARCHAR(64)     NOT NULL,
    type                VARCHAR(50)     NOT NULL,   -- FRIEND_REQUEST, PARTY_INVITE, MENTION, etc.
    title               VARCHAR(255)    NOT NULL,
    message             TEXT            NOT NULL,
    source_event_type   VARCHAR(100),              -- original Kafka event type (e.g. USER_FRIEND_REQUEST)
    source_user_id      VARCHAR(64),               -- who triggered the event (nullable for system events)
    reference_id        VARCHAR(128),              -- partyId / movieId / conversationId etc.
    is_read             BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    expires_at          TIMESTAMPTZ                                -- null = never expires
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_id         ON notifications (user_id);
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread     ON notifications (user_id, is_read) WHERE is_read = FALSE;
CREATE INDEX IF NOT EXISTS idx_notifications_created_at      ON notifications (created_at DESC);

-- ── notification_preferences ──────────────────────────────────────────────────
-- Per-user opt-in/out channels and quiet hours.
CREATE TABLE IF NOT EXISTS notification_preferences (
    user_id             VARCHAR(64)     PRIMARY KEY,
    in_app_enabled      BOOLEAN         NOT NULL DEFAULT TRUE,
    push_enabled        BOOLEAN         NOT NULL DEFAULT TRUE,
    email_enabled       BOOLEAN         NOT NULL DEFAULT FALSE,
    -- quiet hours stored as HH:MM local time strings; NULL = no quiet hours
    quiet_hours_start   VARCHAR(5),
    quiet_hours_end     VARCHAR(5),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);
