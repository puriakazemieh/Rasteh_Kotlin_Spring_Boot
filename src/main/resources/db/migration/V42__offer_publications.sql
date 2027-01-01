ALTER TABLE shop_products ADD COLUMN publication_key UUID;
ALTER TABLE shop_products ADD COLUMN archived_at TIMESTAMPTZ;
ALTER TABLE shop_products ADD CONSTRAINT archived_product_is_inactive CHECK (archived_at IS NULL OR NOT active);

CREATE TABLE offer_publications (
    shop_id BIGINT NOT NULL REFERENCES shops(id),
    actor_id BIGINT NOT NULL REFERENCES users(id),
    request_id UUID NOT NULL,
    product_id BIGINT NOT NULL UNIQUE REFERENCES shop_products(id),
    jpeg BYTEA,
    request_body JSONB NOT NULL,
    PRIMARY KEY (shop_id, actor_id, request_id)
);
