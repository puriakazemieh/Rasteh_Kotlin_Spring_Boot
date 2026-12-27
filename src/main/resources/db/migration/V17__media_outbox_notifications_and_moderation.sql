-- Phase 13: safe media quarantine pipeline, transactional notification outbox/preferences,
-- and moderation/support case queues with SLA and audit.
-- Expand-only.

CREATE TABLE IF NOT EXISTS media_upload_intents (
    id UUID PRIMARY KEY,
    owner_user_id BIGINT NOT NULL REFERENCES users(id),
    object_key VARCHAR(255) NOT NULL UNIQUE,
    original_filename_meta VARCHAR(255),
    declared_mime VARCHAR(100) NOT NULL,
    detected_mime VARCHAR(100),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    classification VARCHAR(16) NOT NULL CHECK (classification IN ('PUBLIC', 'PRIVATE')),
    status VARCHAR(24) NOT NULL DEFAULT 'INTENT'
        CHECK (status IN ('INTENT', 'QUARANTINED', 'SCANNED', 'PUBLISHED', 'REJECTED', 'DELETED')),
    sha256 VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_media_upload_intents_status ON media_upload_intents(status, created_at);

CREATE TABLE IF NOT EXISTS notification_outbox (
    id UUID PRIMARY KEY,
    dedupe_key VARCHAR(160) NOT NULL UNIQUE,
    recipient_user_id BIGINT NOT NULL REFERENCES users(id),
    channel VARCHAR(16) NOT NULL CHECK (channel IN ('IN_APP', 'SMS', 'PUSH', 'EMAIL')),
    template_key VARCHAR(64) NOT NULL,
    mandatory BOOLEAN NOT NULL DEFAULT FALSE,
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'DEAD_LETTER')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_notification_outbox_pending ON notification_outbox(status, next_attempt_at)
    WHERE status IN ('PENDING', 'FAILED');

CREATE TABLE IF NOT EXISTS notification_preferences (
    user_id BIGINT NOT NULL REFERENCES users(id),
    channel VARCHAR(16) NOT NULL CHECK (channel IN ('IN_APP', 'SMS', 'PUSH', 'EMAIL')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, channel)
);

CREATE TABLE IF NOT EXISTS support_moderation_cases (
    id UUID PRIMARY KEY,
    queue_type VARCHAR(24) NOT NULL CHECK (queue_type IN ('SHOP', 'PRODUCT', 'REVIEW', 'REPORT', 'CHAT', 'MEDIA')),
    target_id VARCHAR(120) NOT NULL,
    severity VARCHAR(16) NOT NULL CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'ASSIGNED', 'RESOLVED', 'APPEALED', 'CLOSED')),
    assigned_admin_id BIGINT REFERENCES users(id),
    sla_due_at TIMESTAMPTZ NOT NULL,
    audit_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_support_moderation_queue ON support_moderation_cases(status, severity, sla_due_at);
