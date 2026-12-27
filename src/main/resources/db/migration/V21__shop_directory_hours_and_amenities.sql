-- Task 13D: hyperlocal business directory with split-shift opening hours (Asia/Tehran) and physical amenities.
-- Expand-only.

CREATE TABLE IF NOT EXISTS shop_opening_hours (
    id UUID PRIMARY KEY,
    shop_location_id UUID NOT NULL REFERENCES shop_locations_v1(id),
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 0 AND 6), -- 0=Saturday .. 6=Friday (Iran week)
    shift_index SMALLINT NOT NULL DEFAULT 0 CHECK (shift_index BETWEEN 0 AND 2),
    open_minute SMALLINT CHECK (open_minute BETWEEN 0 AND 1439),
    close_minute SMALLINT CHECK (close_minute BETWEEN 1 AND 1440),
    is_closed BOOLEAN NOT NULL DEFAULT FALSE,
    special_note VARCHAR(160),
    UNIQUE (shop_location_id, day_of_week, shift_index),
    CHECK (is_closed = TRUE OR (open_minute IS NOT NULL AND close_minute IS NOT NULL AND close_minute > open_minute))
);
CREATE INDEX IF NOT EXISTS idx_shop_opening_hours_shop ON shop_opening_hours(shop_location_id, day_of_week);

CREATE TABLE IF NOT EXISTS shop_amenities (
    shop_location_id UUID PRIMARY KEY REFERENCES shop_locations_v1(id),
    has_parking BOOLEAN NOT NULL DEFAULT FALSE,
    near_metro BOOLEAN NOT NULL DEFAULT FALSE,
    accepts_card BOOLEAN NOT NULL DEFAULT TRUE,
    wheelchair_accessible BOOLEAN NOT NULL DEFAULT FALSE,
    wholesale_available BOOLEAN NOT NULL DEFAULT FALSE,
    retail_available BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
