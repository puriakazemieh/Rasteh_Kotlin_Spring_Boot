-- Task 13B: multi-quote RFQ (Reverse Bidding) in local clusters/categories.
-- Expand-only; no financial deposit columns before Task 12 PSP sign-off.

CREATE TABLE IF NOT EXISTS rfq_requests (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    city_id BIGINT REFERENCES cities(id),
    cluster_id UUID REFERENCES geo_clusters(id),
    category_id BIGINT REFERENCES categories(id),
    title VARCHAR(180) NOT NULL,
    description TEXT,
    quantity INTEGER NOT NULL DEFAULT 1 CHECK (quantity > 0),
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'QUOTED', 'ACCEPTED', 'EXPIRED', 'CANCELLED')),
    accepted_quote_id UUID,
    expires_at TIMESTAMPTZ NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_rfq_requests_user ON rfq_requests(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_rfq_requests_cluster_status ON rfq_requests(cluster_id, status, expires_at);

CREATE TABLE IF NOT EXISTS rfq_quotes (
    id UUID PRIMARY KEY,
    rfq_id UUID NOT NULL REFERENCES rfq_requests(id),
    shop_location_id UUID NOT NULL REFERENCES shop_locations_v1(id),
    responder_user_id BIGINT NOT NULL REFERENCES users(id),
    price_minor_units BIGINT NOT NULL CHECK (price_minor_units >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    availability_note TEXT,
    valid_until TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED'
        CHECK (status IN ('SUBMITTED', 'ACCEPTED', 'DECLINED', 'EXPIRED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (rfq_id, shop_location_id)
);
CREATE INDEX IF NOT EXISTS idx_rfq_quotes_rfq ON rfq_quotes(rfq_id, status, price_minor_units);
CREATE INDEX IF NOT EXISTS idx_rfq_quotes_shop ON rfq_quotes(shop_location_id, created_at DESC);
