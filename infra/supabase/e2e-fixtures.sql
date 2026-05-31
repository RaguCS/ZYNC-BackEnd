-- ============================================================
-- ZYNC E2E Test Fixtures — Phase 7.5
-- Run in Supabase SQL Editor once before running the E2E suite.
-- Safe to re-run: all statements use ON CONFLICT DO NOTHING.
-- ============================================================

-- ----------------------------------------------------------------
-- One known category + one known movie that the E2E suite references
-- by fixed ID. Without this row, streaming + watch party steps cannot
-- exercise the real DASH manifest / gRPC Movie lookup paths.
-- ----------------------------------------------------------------

INSERT INTO zync_movie.categories (id, name, slug, description, is_active, created_at)
VALUES (
    'cat_e2e_test',
    'E2E Test',
    'e2e-test',
    'Synthetic category used by the Phase 7.5 E2E test suite. Do not delete.',
    TRUE,
    NOW()
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO zync_movie.movies (
    id, title, description, release_year, duration_mins,
    content_rating, poster_url, backdrop_url, trailer_url, dash_manifest,
    director, language, is_premium, status,
    average_rating, total_ratings, view_count,
    created_at, updated_at
)
VALUES (
    'mov_e2e_test_movie',
    'E2E Test Movie',
    'Synthetic movie used by the Phase 7.5 E2E test suite. Do not delete.',
    2026,
    90,
    'PG',
    'https://example.com/e2e-poster.jpg',
    'https://example.com/e2e-backdrop.jpg',
    'https://example.com/e2e-trailer.mp4',
    'http://localhost/dash/mov_e2e_test_movie/manifest.mpd',
    'E2E Director',
    'en',
    FALSE,
    'ACTIVE',
    0,
    0,
    0,
    NOW(),
    NOW()
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO zync_movie.movie_categories (movie_id, category_id)
VALUES ('mov_e2e_test_movie', 'cat_e2e_test')
ON CONFLICT DO NOTHING;
