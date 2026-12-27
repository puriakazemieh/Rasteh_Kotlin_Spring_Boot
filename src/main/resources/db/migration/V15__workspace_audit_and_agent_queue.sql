-- Phase 10: workspace audit trail and idempotent field-agent offline draft sync.
-- Expand-only; no financial columns are exposed to agent workspace tables.

CREATE TABLE IF NOT EXISTS workspace_audit_events (
    id UUID PRIMARY KEY,
    workspace VARCHAR(24) NOT NULL CHECK (workspace IN ('VENDOR', 'AGENT', 'ADMIN')),
    actor_user_id BIGINT NOT NULL REFERENCES users(id),
    shop_location_id UUID REFERENCES shop_locations_v1(id),
    action VARCHAR(64) NOT NULL,
    reason TEXT,
    detail_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_workspace_audit_created ON workspace_audit_events(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_workspace_audit_workspace ON workspace_audit_events(workspace, created_at DESC);

CREATE TABLE IF NOT EXISTS agent_offline_drafts (
    id UUID PRIMARY KEY,
    agent_user_id BIGINT NOT NULL REFERENCES users(id),
    cluster_id UUID REFERENCES geo_clusters(id),
    client_idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    shop_name VARCHAR(180) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'SYNCED'
        CHECK (status IN ('SYNCED', 'CONFLICT', 'PENDING_CLAIM')),
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_agent_offline_drafts_agent ON agent_offline_drafts(agent_user_id, created_at DESC);
