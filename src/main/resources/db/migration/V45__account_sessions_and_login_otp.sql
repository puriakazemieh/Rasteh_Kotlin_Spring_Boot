ALTER TABLE users ADD COLUMN login_otp_code varchar(6);
ALTER TABLE users ADD COLUMN login_otp_expires_at timestamptz;
ALTER TABLE users ADD COLUMN login_otp_resend_at timestamptz;

ALTER TABLE refresh_tokens ADD COLUMN session_id uuid NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE refresh_tokens ADD COLUMN client_kind varchar(20) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE refresh_tokens ADD COLUMN session_started_at timestamptz;
ALTER TABLE refresh_tokens ADD COLUMN rotated boolean NOT NULL DEFAULT false;

UPDATE refresh_tokens SET session_started_at = created_at;
ALTER TABLE refresh_tokens ALTER COLUMN session_started_at SET NOT NULL;
CREATE UNIQUE INDEX uq_refresh_tokens_active_session
    ON refresh_tokens(user_id, session_id) WHERE revoked_at IS NULL;
