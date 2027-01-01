ALTER TABLE refresh_tokens ADD COLUMN otp_verified_phone VARCHAR(255);

CREATE TABLE seller_payout_inquiry_throttle (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    started_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE seller_payout_ownership ADD COLUMN verified_phone VARCHAR(255);

ALTER TABLE users ADD COLUMN login_otp_phone VARCHAR(255);

ALTER TABLE seller_payout_ownership DROP CONSTRAINT seller_payout_ownership_status_check;
ALTER TABLE seller_payout_ownership ADD CONSTRAINT seller_payout_ownership_status_check
    CHECK (status IN ('VERIFIED', 'MISMATCH', 'IDENTITY_MISMATCH', 'UNAVAILABLE'));
