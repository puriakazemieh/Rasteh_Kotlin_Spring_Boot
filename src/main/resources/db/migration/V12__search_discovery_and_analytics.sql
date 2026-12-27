-- Phase 08: canonical search normalization, geo coordinates, brand aliases and privacy-aware search analytics.
-- Expand-only; uses indexed Haversine until PostGIS is enabled on the managed database.

ALTER TABLE canonical_products ADD COLUMN IF NOT EXISTS normalized_title VARCHAR(280);
CREATE INDEX IF NOT EXISTS idx_canonical_products_normalized_title ON canonical_products(normalized_title);

ALTER TABLE shop_locations_v1 ADD COLUMN IF NOT EXISTS normalized_name VARCHAR(200);
ALTER TABLE shop_locations_v1 ADD COLUMN IF NOT EXISTS lat DOUBLE PRECISION;
ALTER TABLE shop_locations_v1 ADD COLUMN IF NOT EXISTS lng DOUBLE PRECISION;
CREATE INDEX IF NOT EXISTS idx_shop_locations_v1_normalized_name ON shop_locations_v1(normalized_name);
CREATE INDEX IF NOT EXISTS idx_shop_locations_v1_point ON shop_locations_v1(lat, lng)
    WHERE lat IS NOT NULL AND lng IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_shop_offers_search_mode
    ON shop_offers(active, stale, sale_mode, price_minor_units);

CREATE TABLE IF NOT EXISTS search_brand_aliases (
    alias_normalized VARCHAR(120) PRIMARY KEY,
    canonical_term VARCHAR(120) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS search_events (
    id UUID PRIMARY KEY,
    query_normalized VARCHAR(200) NOT NULL,
    entity_type VARCHAR(16) NOT NULL CHECK (entity_type IN ('ALL', 'SHOP', 'PRODUCT')),
    result_count INTEGER NOT NULL CHECK (result_count >= 0),
    zero_result BOOLEAN NOT NULL DEFAULT FALSE,
    city_id BIGINT,
    cluster_id UUID,
    clicked_entity_id VARCHAR(120),
    intent VARCHAR(32) NOT NULL DEFAULT 'SEARCH',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_search_events_created ON search_events(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_search_events_zero_result ON search_events(zero_result, created_at DESC)
    WHERE zero_result = TRUE;
