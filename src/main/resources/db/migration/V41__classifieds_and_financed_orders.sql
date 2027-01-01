CREATE TABLE personal_ads (
    id UUID PRIMARY KEY,
    owner_id BIGINT NOT NULL REFERENCES users(id),
    category_id BIGINT NOT NULL REFERENCES rastehs(id),
    city_id BIGINT NOT NULL REFERENCES cities(id),
    title VARCHAR(120) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    neighborhood VARCHAR(100) NOT NULL,
    used BOOLEAN NOT NULL,
    price BIGINT NOT NULL CHECK (price > 0),
    state VARCHAR(20) NOT NULL CHECK (state IN ('PENDING','ACTIVE','REJECTED','APPEALED','CLOSED','REPORTED')),
    revision INT NOT NULL DEFAULT 0,
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    promoted_until TIMESTAMP WITH TIME ZONE,
    views BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX ad_queue ON personal_ads(state,submitted_at);
CREATE INDEX ad_owner ON personal_ads(owner_id,submitted_at);
CREATE TABLE personal_ad_events (
    ad_id UUID NOT NULL REFERENCES personal_ads(id),
    revision INT NOT NULL,
    actor_id BIGINT NOT NULL REFERENCES users(id),
    action VARCHAR(24) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    happened_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(ad_id,revision)
);
CREATE TABLE credit_accounts (
    user_id BIGINT PRIMARY KEY REFERENCES users(id),
    ceiling BIGINT NOT NULL CHECK (ceiling >= 0),
    granted_by BIGINT NOT NULL REFERENCES users(id),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE financed_orders (
    order_id BIGINT PRIMARY KEY REFERENCES marketplace_orders(id),
    buyer_id BIGINT NOT NULL REFERENCES users(id),
    seller_id BIGINT NOT NULL REFERENCES users(id),
    product_id BIGINT NOT NULL REFERENCES shop_products(id),
    request_id UUID NOT NULL,
    fee_bps INT NOT NULL CHECK (fee_bps BETWEEN 0 AND 9999),
    withdrawal_id BIGINT REFERENCES withdrawal_requests(id),
    UNIQUE(buyer_id,request_id),
    CHECK(buyer_id <> seller_id)
);
CREATE INDEX financed_seller ON financed_orders(seller_id,withdrawal_id);
CREATE TABLE credit_dues (
    order_id BIGINT NOT NULL REFERENCES financed_orders(order_id),
    sequence_no INT NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    due_date DATE NOT NULL,
    reminded BOOLEAN NOT NULL DEFAULT FALSE,
    paid_at TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY(order_id,sequence_no)
);

ALTER TABLE personal_ads ADD COLUMN photo TEXT;
ALTER TABLE personal_ads ADD COLUMN final_price BIGINT CHECK (final_price > 0);
ALTER TABLE personal_ads ADD COLUMN urgent_until TIMESTAMP WITH TIME ZONE;
ALTER TABLE personal_ads ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE;
CREATE TABLE ad_daily_views (
    ad_id UUID NOT NULL REFERENCES personal_ads(id),
    viewed_on DATE NOT NULL,
    hits BIGINT NOT NULL,
    PRIMARY KEY(ad_id,viewed_on)
);
CREATE TABLE ad_messages (
    id UUID PRIMARY KEY,
    ad_id UUID NOT NULL REFERENCES personal_ads(id),
    buyer_id BIGINT NOT NULL REFERENCES users(id),
    sender_id BIGINT NOT NULL REFERENCES users(id),
    body VARCHAR(1000) NOT NULL,
    offer BIGINT CHECK (offer > 0),
    sent_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ad_inbox ON ad_messages(ad_id,buyer_id,sent_at);
