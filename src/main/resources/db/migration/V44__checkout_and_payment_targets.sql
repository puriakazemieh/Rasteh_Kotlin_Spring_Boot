ALTER TABLE orders ADD COLUMN checkout_key varchar(100);
ALTER TABLE orders ADD COLUMN checkout_fingerprint text;
ALTER TABLE orders ADD COLUMN payment_mode varchar(20);
ALTER TABLE orders ADD COLUMN checkout_discount_id bigint;
ALTER TABLE orders ADD COLUMN checkout_discount numeric(12,2) NOT NULL DEFAULT 0;
CREATE UNIQUE INDEX uq_orders_checkout_key ON orders(user_id, checkout_key) WHERE checkout_key IS NOT NULL;

ALTER TABLE payments ADD COLUMN purpose varchar(20);
ALTER TABLE payments ADD COLUMN target_id varchar(80);
CREATE INDEX ix_payments_target ON payments(user_id, purpose, target_id);

ALTER TABLE financed_orders ADD COLUMN quantity integer NOT NULL DEFAULT 1;
ALTER TABLE financed_orders ADD COLUMN shipping bigint NOT NULL DEFAULT 0;
ALTER TABLE financed_orders ADD COLUMN delivery varchar(20) NOT NULL DEFAULT 'PICKUP';
ALTER TABLE financed_orders ADD COLUMN address_snapshot text;
ALTER TABLE financed_orders ADD COLUMN first_method varchar(20) NOT NULL DEFAULT 'WALLET';
ALTER TABLE financed_orders ADD COLUMN address_id bigint;

ALTER TABLE rfq_quotes ADD COLUMN shipping_minor_units bigint NOT NULL DEFAULT 0;
CREATE TABLE wholesale_checkouts (
    rfq_id uuid PRIMARY KEY REFERENCES rfq_requests(id),
    quote_id uuid NOT NULL UNIQUE REFERENCES rfq_quotes(id),
    buyer_id bigint NOT NULL REFERENCES users(id),
    quantity integer NOT NULL CHECK (quantity > 0),
    subtotal bigint NOT NULL CHECK (subtotal > 0),
    shipping bigint NOT NULL CHECK (shipping >= 0),
    total bigint NOT NULL CHECK (total > 0),
    valid_until timestamptz NOT NULL,
    paid_at timestamptz,
    invoice_details varchar(300)
);
