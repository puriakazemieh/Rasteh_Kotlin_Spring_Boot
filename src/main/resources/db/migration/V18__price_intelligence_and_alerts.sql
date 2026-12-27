-- Task 13A: append-only IRR integer price history and idempotent price-drop alerts.
-- Expand-only; no floating-point money columns.

CREATE TABLE IF NOT EXISTS offer_price_history (
    id UUID PRIMARY KEY,
    offer_id UUID NOT NULL REFERENCES shop_offers(id),
    product_id UUID NOT NULL REFERENCES canonical_products(id),
    price_minor_units BIGINT NOT NULL CHECK (price_minor_units >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_offer_price_history_product_time
    ON offer_price_history(product_id, recorded_at DESC);
CREATE INDEX IF NOT EXISTS idx_offer_price_history_offer_time
    ON offer_price_history(offer_id, recorded_at DESC);

CREATE TABLE IF NOT EXISTS price_drop_alerts (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    product_id UUID NOT NULL REFERENCES canonical_products(id),
    target_price_minor_units BIGINT NOT NULL CHECK (target_price_minor_units > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    last_triggered_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, product_id)
);
CREATE INDEX IF NOT EXISTS idx_price_drop_alerts_product_active
    ON price_drop_alerts(product_id, active) WHERE active = TRUE;
