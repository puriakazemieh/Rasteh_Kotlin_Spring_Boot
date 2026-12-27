-- Phase 09: canonical saved/follow, non-financial quote/reservation lifecycle,
-- typed trust reviews (no single blended ranking score), moderation reports, and WVLO trust events.
-- Expand-only; no financial deposit or hold columns are created (deferred to Task 12).

CREATE TABLE IF NOT EXISTS saved_items (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    target_type VARCHAR(16) NOT NULL CHECK (target_type IN ('SHOP', 'PRODUCT', 'OFFER')),
    target_id VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, target_type, target_id)
);
CREATE INDEX IF NOT EXISTS idx_saved_items_user_created ON saved_items(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS shop_follows (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    shop_location_id UUID NOT NULL REFERENCES shop_locations_v1(id),
    notify_price_drop BOOLEAN NOT NULL DEFAULT TRUE,
    notify_restock BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, shop_location_id)
);
CREATE INDEX IF NOT EXISTS idx_shop_follows_user ON shop_follows(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS quote_reservations (
    id UUID PRIMARY KEY,
    offer_id UUID NOT NULL REFERENCES shop_offers(id),
    shop_location_id UUID NOT NULL REFERENCES shop_locations_v1(id),
    user_id BIGINT NOT NULL REFERENCES users(id),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    status VARCHAR(24) NOT NULL DEFAULT 'REQUESTED'
        CHECK (status IN ('REQUESTED', 'QUOTED', 'CONFIRMED', 'VISITED', 'CANCELLED', 'EXPIRED', 'REJECTED')),
    merchant_note TEXT,
    expires_at TIMESTAMPTZ NOT NULL,
    visit_code_hash VARCHAR(64),
    visit_code_used_at TIMESTAMPTZ,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_quote_reservations_user ON quote_reservations(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_quote_reservations_shop_status ON quote_reservations(shop_location_id, status, expires_at);

CREATE TABLE IF NOT EXISTS trust_reviews (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    shop_location_id UUID NOT NULL REFERENCES shop_locations_v1(id),
    product_id UUID REFERENCES canonical_products(id),
    reservation_id UUID REFERENCES quote_reservations(id),
    review_type VARCHAR(32) NOT NULL
        CHECK (review_type IN ('VERIFIED_PURCHASE', 'VERIFIED_RESERVATION_OR_VISIT', 'GENERAL')),
    rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT,
    merchant_reply TEXT,
    appeal_status VARCHAR(20) NOT NULL DEFAULT 'NONE'
        CHECK (appeal_status IN ('NONE', 'PENDING', 'ACCEPTED', 'REJECTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, shop_location_id, review_type)
);
CREATE INDEX IF NOT EXISTS idx_trust_reviews_shop ON trust_reviews(shop_location_id, review_type, created_at DESC);

CREATE TABLE IF NOT EXISTS moderation_reports (
    id UUID PRIMARY KEY,
    reporter_user_id BIGINT NOT NULL REFERENCES users(id),
    target_type VARCHAR(16) NOT NULL CHECK (target_type IN ('SHOP', 'PRODUCT', 'OFFER', 'REVIEW', 'USER')),
    target_id VARCHAR(120) NOT NULL,
    reason VARCHAR(32) NOT NULL CHECK (reason IN ('SPAM', 'SCAM', 'WRONG_PRICE', 'OUT_OF_STOCK', 'ABUSIVE', 'OTHER')),
    detail TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'IN_REVIEW', 'RESOLVED', 'REJECTED', 'APPEALED')),
    audit_note TEXT,
    reviewed_by_user_id BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_moderation_reports_status ON moderation_reports(status, created_at ASC);

CREATE TABLE IF NOT EXISTS trust_events (
    id UUID PRIMARY KEY,
    event_type VARCHAR(48) NOT NULL,
    user_id BIGINT REFERENCES users(id),
    shop_location_id UUID REFERENCES shop_locations_v1(id),
    reservation_id UUID REFERENCES quote_reservations(id),
    wvlo BOOLEAN NOT NULL DEFAULT FALSE,
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_trust_events_wvlo ON trust_events(wvlo, created_at DESC);
