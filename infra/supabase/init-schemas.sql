-- ╔══════════════════════════════════════════════════════════════════╗
-- ║  ZYNC — Supabase Schema Initialization                         ║
-- ║  Run this ONCE on your Supabase SQL Editor to create schemas.  ║
-- ║  Each microservice gets its own schema for data isolation.     ║
-- ╚══════════════════════════════════════════════════════════════════╝

CREATE SCHEMA IF NOT EXISTS zync_auth;
CREATE SCHEMA IF NOT EXISTS zync_user;
CREATE SCHEMA IF NOT EXISTS zync_chat;

-- Grant usage to the default postgres role (Supabase uses this)
GRANT ALL ON SCHEMA zync_auth TO postgres;
GRANT ALL ON SCHEMA zync_user TO postgres;
GRANT ALL ON SCHEMA zync_chat TO postgres;

-- Phase 3: Movie Service schema
CREATE SCHEMA IF NOT EXISTS zync_movie;
GRANT ALL ON SCHEMA zync_movie TO postgres;

-- Phase 4: Streaming Service schema
CREATE SCHEMA IF NOT EXISTS zync_streaming;
GRANT ALL ON SCHEMA zync_streaming TO postgres;

-- Phase 5: Watch Party Service schema
CREATE SCHEMA IF NOT EXISTS zync_party;
GRANT ALL ON SCHEMA zync_party TO postgres;

-- Phase 6: Notification Service schema
CREATE SCHEMA IF NOT EXISTS zync_notification;
GRANT ALL ON SCHEMA zync_notification TO postgres;

