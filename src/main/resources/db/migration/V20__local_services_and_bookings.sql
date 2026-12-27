-- Task 13C: local services catalog with transparent IRR base tariffs, verified specialists,
-- time-slot bookings (no double-booking), and single-use completion code with warranty.
-- Expand-only; no online payment capture before Task 12 PSP sign-off.

CREATE TABLE IF NOT EXISTS service_catalog_items (
    id UUID PRIMARY KEY,
    category_id BIGINT REFERENCES categories(id),
    title VARCHAR(180) NOT NULL,
    description TEXT,
    base_tariff_minor_units BIGINT NOT NULL CHECK (base_tariff_minor_units >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    pricing_type VARCHAR(16) NOT NULL CHECK (pricing_type IN ('FIXED', 'ESTIMATE', 'QUOTE_ONLY')),
    warranty_days INTEGER NOT NULL DEFAULT 7 CHECK (warranty_days >= 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_service_catalog_active ON service_catalog_items(active, category_id);

CREATE TABLE IF NOT EXISTS specialist_profiles (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES users(id),
    shop_location_id UUID REFERENCES shop_locations_v1(id),
    display_name VARCHAR(180) NOT NULL,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    skills_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    service_areas_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_specialist_profiles_verified ON specialist_profiles(verified);

CREATE TABLE IF NOT EXISTS service_bookings (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    service_item_id UUID NOT NULL REFERENCES service_catalog_items(id),
    specialist_id UUID NOT NULL REFERENCES specialist_profiles(id),
    slot_start TIMESTAMPTZ NOT NULL,
    slot_end TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED'
        CHECK (status IN ('REQUESTED', 'ASSIGNED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'DISPUTED')),
    estimated_minor_units BIGINT NOT NULL CHECK (estimated_minor_units >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    completion_code_hash VARCHAR(64),
    completion_code_used_at TIMESTAMPTZ,
    warranty_until TIMESTAMPTZ,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (slot_end > slot_start)
);
CREATE INDEX IF NOT EXISTS idx_service_bookings_specialist_slot
    ON service_bookings(specialist_id, status, slot_start, slot_end);
CREATE INDEX IF NOT EXISTS idx_service_bookings_user
    ON service_bookings(user_id, created_at DESC);
