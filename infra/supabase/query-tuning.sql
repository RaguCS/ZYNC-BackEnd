-- ============================================================
-- ZYNC PostgreSQL Query Tuning — Phase 7.4
-- Run in Supabase SQL Editor (postgres role)
-- Safe to re-run: all statements use IF NOT EXISTS / CREATE INDEX CONCURRENTLY
-- ============================================================

-- ============================================================
-- 1. pg_trgm extension (required for GIN trigram indexes)
--    Enables fast ILIKE '%q%' and LIKE '%q%' without full scans.
-- ============================================================
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ============================================================
-- 2. zync_user schema — User search
--    Problem: findByUsernameContainingIgnoreCaseOrDisplayNameContainingIgnoreCase
--    generates: WHERE LOWER(username) LIKE '%q%' OR LOWER(display_name) LIKE '%q%'
--    Both predicates are leading-wildcard → full table scan.
--    Fix: GIN trigram index on the lowercased expression columns.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_users_username_trgm
    ON zync_user.users USING GIN (LOWER(username) gin_trgm_ops);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_users_display_name_trgm
    ON zync_user.users USING GIN (LOWER(display_name) gin_trgm_ops);

-- ============================================================
-- 3. zync_chat schema — Message global search
--    Problem: searchGlobal crosses conversation_members JOIN messages
--    then does LOWER(content) LIKE '%q%' — no index on content.
--    Fix: GIN trigram on content; partial (deleted_at IS NULL) keeps
--    the index small and avoids scanning soft-deleted rows.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_messages_content_trgm
    ON zync_chat.messages USING GIN (LOWER(content) gin_trgm_ops)
    WHERE deleted_at IS NULL;

-- The existing (conversation_id, created_at DESC) index only helps after
-- the content filter. Add a partial variant that excludes deleted rows
-- so ORDER BY created_at DESC can use it efficiently.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_messages_conv_created_active
    ON zync_chat.messages (conversation_id, created_at DESC)
    WHERE deleted_at IS NULL;

-- ============================================================
-- 4. zync_chat schema — Channel discovery
--    Problem: discoverChannels does LOWER(title) LIKE '%q%' on
--    conversations where is_public=true AND type='CHANNEL'.
--    Fix: GIN trigram on title + composite B-tree on (is_public, type)
--    for the equality predicates.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conversations_title_trgm
    ON zync_chat.conversations USING GIN (LOWER(title) gin_trgm_ops);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conversations_public_type
    ON zync_chat.conversations (is_public, type);

-- ============================================================
-- 5. zync_chat schema — findUserConversations
--    Problem: query joins conversation_members → conversations,
--    filters cm.user_id + cm.archived, sorts by conversations.last_activity_at DESC.
--    No index on (user_id, archived) in conversation_members or last_activity_at
--    in conversations.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conv_members_user_archived
    ON zync_chat.conversation_members (user_id, archived);

CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_conversations_last_activity
    ON zync_chat.conversations (last_activity_at DESC);

-- ============================================================
-- 6. zync_user schema — findByUserIdAndStatus (Contact list)
--    Problem: single index on (user_id, contact_id) (unique constraint)
--    doesn't satisfy WHERE user_id = ? AND status = ?.
--    Fix: composite B-tree on (user_id, status).
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_contacts_user_status
    ON zync_user.contacts (user_id, status);

-- ============================================================
-- 7. zync_movie schema — findUserActivity (MovieRating aggregate)
--    Problem: GROUP BY user_id has no supporting index; every query
--    requires a full table scan + hash aggregate.
--    Fix: B-tree index on user_id.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_movie_ratings_user_id
    ON zync_movie.movie_ratings (user_id);

-- ============================================================
-- 8. zync_streaming schema — watch_progress recent history
--    Problem: findByUserIdOrderByLastWatchedAtDesc uses existing
--    idx_watch_progress_user_id (single column) but Postgres must
--    re-sort all rows for that user by last_watched_at.
--    Fix: replace single-column with composite (user_id, last_watched_at DESC).
--    We add the composite; the old single-column index remains (harmless)
--    until a DBA drops it manually after confirming query plans.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_watch_progress_user_activity
    ON zync_streaming.watch_progress (user_id, last_watched_at DESC);

-- ============================================================
-- 9. zync_auth schema — findByTokenAndRevokedFalse
--    Problem: token has a unique index but it covers all rows including
--    revoked ones; once most tokens are revoked the planner may prefer
--    a partial scan anyway, but a partial index makes hot-path lookups
--    significantly cheaper.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_refresh_tokens_active
    ON zync_auth.refresh_tokens (token)
    WHERE revoked = false;

-- ============================================================
-- 10. zync_party schema — expiration sweep (Watch Party)
--     Problem: findByStatusNotAndExpiresAtBefore scans all watch_parties
--     including ENDED ones. A partial index excluding ENDED rows keeps
--     the index tiny — only active/waiting parties need expiration checks.
-- ============================================================
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_watch_parties_expires_active
    ON zync_party.watch_parties (expires_at)
    WHERE status != 'ENDED';
