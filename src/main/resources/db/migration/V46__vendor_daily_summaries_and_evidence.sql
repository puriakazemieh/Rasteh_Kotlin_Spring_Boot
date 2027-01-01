ALTER TABLE marketplace_orders ADD COLUMN completed_at timestamptz;
CREATE INDEX ix_marketplace_orders_completed ON marketplace_orders(shop_id, completed_at) WHERE completed_at IS NOT NULL;

CREATE TABLE shop_daily_page_views (
    shop_id bigint NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
    visit_day date NOT NULL,
    total bigint NOT NULL CHECK (total >= 0),
    PRIMARY KEY (shop_id, visit_day)
);
CREATE INDEX ix_conversations_shop_inbox ON conversations(shop_id, last_message_at DESC, id DESC);

CREATE TABLE application_evidence_content (
    evidence_id uuid PRIMARY KEY REFERENCES application_evidence(id) ON DELETE CASCADE,
    jpeg_base64 text NOT NULL
);
CREATE INDEX ix_application_evidence_application ON application_evidence(application_id);

CREATE TABLE shop_claim_challenges (
    claim_id uuid PRIMARY KEY REFERENCES shop_claims(id) ON DELETE CASCADE,
    code varchar(6) NOT NULL,
    expires_at timestamptz NOT NULL,
    resend_at timestamptz NOT NULL,
    attempts int NOT NULL DEFAULT 0
);
