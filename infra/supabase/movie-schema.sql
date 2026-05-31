-- ╔══════════════════════════════════════════════════════════════════╗
-- ║  ZYNC — Movie Service Schema (zync_movie)                      ║
-- ║  Run in Supabase SQL Editor AFTER init-schemas.sql             ║
-- ║  Hibernate DDL auto=update will also create/sync these tables. ║
-- ╚══════════════════════════════════════════════════════════════════╝

-- ─── movies ──────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS zync_movie.movies (
    id              VARCHAR(36)     PRIMARY KEY,
    title           VARCHAR(500)    NOT NULL,
    description     TEXT,
    release_year    INT,
    duration_mins   INT,
    content_rating  VARCHAR(10),
    poster_url      VARCHAR(2048),
    backdrop_url    VARCHAR(2048),
    trailer_url     VARCHAR(2048),
    dash_manifest   VARCHAR(2048),
    director        VARCHAR(255),
    language        VARCHAR(50),
    is_premium      BOOLEAN         NOT NULL DEFAULT FALSE,
    status          VARCHAR(20)     NOT NULL DEFAULT 'INACTIVE',
    average_rating  DECIMAL(3,2)    NOT NULL DEFAULT 0.0,
    total_ratings   INT             NOT NULL DEFAULT 0,
    view_count      BIGINT          NOT NULL DEFAULT 0,
    created_at      TIMESTAMP       NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP       NOT NULL DEFAULT NOW()
);

-- GIN full-text search index (PostgreSQL equivalent of MySQL FULLTEXT)
CREATE INDEX IF NOT EXISTS idx_movies_fts
    ON zync_movie.movies
    USING GIN (to_tsvector('english', COALESCE(title, '') || ' ' || COALESCE(description, '')));

CREATE INDEX IF NOT EXISTS idx_movies_status_year    ON zync_movie.movies (status, release_year    DESC);
CREATE INDEX IF NOT EXISTS idx_movies_status_rating  ON zync_movie.movies (status, average_rating  DESC);
CREATE INDEX IF NOT EXISTS idx_movies_status_views   ON zync_movie.movies (status, view_count      DESC);
CREATE INDEX IF NOT EXISTS idx_movies_status_premium ON zync_movie.movies (status, is_premium);

-- ─── categories ──────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS zync_movie.categories (
    id          VARCHAR(36)     PRIMARY KEY,
    name        VARCHAR(100)    NOT NULL UNIQUE,
    slug        VARCHAR(100)    NOT NULL UNIQUE,
    description TEXT,
    icon_url    VARCHAR(2048),
    is_active   BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP       NOT NULL DEFAULT NOW()
);

-- ─── movie_categories (many-to-many join) ────────────────────────────
CREATE TABLE IF NOT EXISTS zync_movie.movie_categories (
    movie_id    VARCHAR(36) NOT NULL REFERENCES zync_movie.movies(id)     ON DELETE CASCADE,
    category_id VARCHAR(36) NOT NULL REFERENCES zync_movie.categories(id) ON DELETE CASCADE,
    PRIMARY KEY (movie_id, category_id)
);
CREATE INDEX IF NOT EXISTS idx_movie_categories_cat ON zync_movie.movie_categories (category_id);

-- ─── cast_members ─────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS zync_movie.cast_members (
    id          VARCHAR(36)     PRIMARY KEY,
    name        VARCHAR(255)    NOT NULL,
    photo_url   VARCHAR(2048),
    bio         TEXT,
    birth_date  DATE,
    nationality VARCHAR(100),
    created_at  TIMESTAMP       NOT NULL DEFAULT NOW()
);

-- ─── movie_cast (many-to-many join with role metadata) ────────────────
CREATE TABLE IF NOT EXISTS zync_movie.movie_cast (
    id              VARCHAR(36)     PRIMARY KEY,
    movie_id        VARCHAR(36)     NOT NULL REFERENCES zync_movie.movies(id)       ON DELETE CASCADE,
    cast_member_id  VARCHAR(36)     NOT NULL REFERENCES zync_movie.cast_members(id),
    character_name  VARCHAR(255),
    role_type       VARCHAR(20)     NOT NULL DEFAULT 'SUPPORTING',
    cast_order      INT             NOT NULL DEFAULT 0,
    UNIQUE (movie_id, cast_member_id)
);
CREATE INDEX IF NOT EXISTS idx_movie_cast_order ON zync_movie.movie_cast (movie_id, cast_order ASC);

-- ─── movie_ratings ───────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS zync_movie.movie_ratings (
    id          VARCHAR(36)     PRIMARY KEY,
    movie_id    VARCHAR(36)     NOT NULL REFERENCES zync_movie.movies(id) ON DELETE CASCADE,
    user_id     VARCHAR(36)     NOT NULL,
    rating      DECIMAL(3,1)    NOT NULL CHECK (rating >= 0.5 AND rating <= 5.0),
    review      TEXT,
    created_at  TIMESTAMP       NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP       NOT NULL DEFAULT NOW(),
    UNIQUE (movie_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_movie_ratings_movie ON zync_movie.movie_ratings (movie_id, rating DESC);
