-- ============================================================
-- ZYNC Astra DB (Cassandra) — chat keyspace schema
-- Run via cqlsh against the zync_chat keyspace, or via the
-- Python cassandra-driver one-off used in Phase 7.5.x.
--
-- Reason this exists: Spring Data Cassandra's
-- schema-action=CREATE_IF_NOT_EXISTS only runs when
-- @EntityScan / entity-base-package config exposes the
-- @Table classes — that wiring is not in place, so the
-- table must be created explicitly.
-- ============================================================

CREATE TABLE IF NOT EXISTS zync_chat.chat_messages (
    conversation_id            text,
    created_at                 timestamp,
    message_id                 text,
    sender_id                  text,
    sender_username            text,
    sender_display_name        text,
    sender_avatar_url          text,
    type                       text,
    content                    text,
    mentions                   list<text>,
    reply_to_message_id        text,
    forwarded_from_message_id  text,
    view_once                  boolean,
    max_views                  int,
    is_pinned                  boolean,
    status                     text,
    disappears_at              timestamp,
    edited_at                  timestamp,
    deleted_at                 timestamp,
    PRIMARY KEY (conversation_id, created_at)
) WITH CLUSTERING ORDER BY (created_at DESC);