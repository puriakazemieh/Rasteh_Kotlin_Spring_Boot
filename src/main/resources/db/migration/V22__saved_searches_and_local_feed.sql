-- Task 13E: saved searches with per-user cap, smart alert digest tracking, and local discovery feed indexes.
-- Expand-only.

CREATE TABLE IF NOT EXISTS saved_searches (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    query_raw VARCHAR(200) NOT NULL,
    query_normalized VARCHAR(200) NOT NULL,
    city_id BIGINT REFERENCES cities(id),
    cluster_id UUID REFERENCES geo_clusters(id),
    max_price_minor_units BIGINT CHECK (max_price_minor_units IS NULL OR max_price_minor_units > 0),
    notify_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_notified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_saved_searches_user ON saved_searches(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_saved_searches_notify ON saved_searches(notify_enabled, city_id)
    WHERE notify_enabled = TRUE;
