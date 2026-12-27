-- Phase 12: single-shop pickup-first commerce, immutable line snapshots,
-- append-only IRR integer ledger and reconciliation runs.
-- Expand-only; live PSP payments remain disabled-by-default until legal/PSP sign-off.

CREATE TABLE IF NOT EXISTS commerce_orders (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    shop_location_id UUID NOT NULL REFERENCES shop_locations_v1(id),
    status VARCHAR(24) NOT NULL DEFAULT 'PLACED' CHECK (status IN (
        'PLACED', 'PAYMENT_PENDING', 'PAID', 'CONFIRMED', 'READY_FOR_PICKUP',
        'COMPLETED', 'FAILED', 'EXPIRED', 'CANCEL_REQUESTED', 'CANCELLED',
        'REFUND_PENDING', 'REFUNDED', 'MANUAL_REVIEW'
    )),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    payable_total_minor_units BIGINT NOT NULL CHECK (payable_total_minor_units >= 0),
    wallet_paid_minor_units BIGINT NOT NULL DEFAULT 0 CHECK (wallet_paid_minor_units >= 0),
    gateway_paid_minor_units BIGINT NOT NULL CHECK (gateway_paid_minor_units >= 0),
    pickup_code_hash VARCHAR(64),
    pickup_code_used_at TIMESTAMPTZ,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (wallet_paid_minor_units + gateway_paid_minor_units = payable_total_minor_units)
);
CREATE INDEX IF NOT EXISTS idx_commerce_orders_user ON commerce_orders(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_commerce_orders_shop_status ON commerce_orders(shop_location_id, status);

CREATE TABLE IF NOT EXISTS commerce_order_lines (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES commerce_orders(id),
    offer_id UUID NOT NULL REFERENCES shop_offers(id),
    product_title_snapshot VARCHAR(255) NOT NULL,
    unit_price_minor_units BIGINT NOT NULL CHECK (unit_price_minor_units >= 0),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    line_total_minor_units BIGINT NOT NULL CHECK (line_total_minor_units >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (line_total_minor_units = unit_price_minor_units * quantity)
);
CREATE INDEX IF NOT EXISTS idx_commerce_order_lines_order ON commerce_order_lines(order_id);

-- Append-only financial ledger: never update or delete rows in application code.
CREATE TABLE IF NOT EXISTS commerce_ledger_entries (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES commerce_orders(id),
    entry_type VARCHAR(16) NOT NULL CHECK (entry_type IN ('CHARGE', 'REFUND', 'ADJUSTMENT', 'REVERSAL')),
    amount_minor_units BIGINT NOT NULL CHECK (amount_minor_units > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'IRR' CHECK (currency = 'IRR'),
    business_ref VARCHAR(120) NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    actor_user_id BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_commerce_ledger_order ON commerce_ledger_entries(order_id, created_at ASC);

CREATE TABLE IF NOT EXISTS commerce_reconciliation_runs (
    id UUID PRIMARY KEY,
    checked_orders INTEGER NOT NULL CHECK (checked_orders >= 0),
    mismatched_orders INTEGER NOT NULL CHECK (mismatched_orders >= 0),
    status VARCHAR(24) NOT NULL CHECK (status IN ('OK', 'MISMATCH_DETECTED')),
    summary_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
