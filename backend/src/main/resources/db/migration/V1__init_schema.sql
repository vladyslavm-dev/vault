-- Vault: Initial schema
-- All tables use workspace_id for tenant isolation.
-- Template data uses workspace_id = 'TEMPLATE' and is never deleted by the janitor.

CREATE TABLE workspaces (
    id              VARCHAR(36) PRIMARY KEY,
    is_demo         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_workspaces_demo_created ON workspaces(is_demo, created_at);

CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    display_name    VARCHAR(50)  NOT NULL,
    role            VARCHAR(20)  NOT NULL,
    workspace_id    VARCHAR(36)  NOT NULL,
    is_demo         BOOLEAN      NOT NULL DEFAULT FALSE,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    system_locked   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    last_login_at   TIMESTAMP WITH TIME ZONE,
    UNIQUE (email, workspace_id)
);
CREATE INDEX idx_users_workspace ON users(workspace_id);

CREATE TABLE assets (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(20)  NOT NULL,
    description     TEXT,
    category        VARCHAR(50)  NOT NULL,
    reference_id    VARCHAR(12)  NOT NULL,
    estimated_value DECIMAL(12,2) CHECK (estimated_value > 0),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    custodian_id    UUID         REFERENCES users(id),
    home_location   VARCHAR(100) NOT NULL,
    workspace_id    VARCHAR(36)  NOT NULL,
    version         INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    UNIQUE (reference_id, workspace_id)
);
CREATE INDEX idx_assets_workspace ON assets(workspace_id);
CREATE INDEX idx_assets_workspace_status ON assets(workspace_id, status);

CREATE TABLE custody_transfers (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id            UUID        NOT NULL REFERENCES assets(id),
    from_custodian_id   UUID        NOT NULL REFERENCES users(id),
    to_custodian_id     UUID        NOT NULL REFERENCES users(id),
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    notes               TEXT,
    state_hash          VARCHAR(64),
    workspace_id        VARCHAR(36) NOT NULL,
    created_at          TIMESTAMP   NOT NULL DEFAULT NOW(),
    resolved_at         TIMESTAMP
);
CREATE INDEX idx_transfers_workspace ON custody_transfers(workspace_id);

CREATE TABLE approval_requests (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id        UUID         NOT NULL REFERENCES assets(id),
    initiator_id    UUID         NOT NULL REFERENCES users(id),
    approver_id     UUID         REFERENCES users(id),
    type            VARCHAR(30)  NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    details         TEXT,
    rejection_reason TEXT,
    idempotency_key VARCHAR(36)  NOT NULL,
    workspace_id    VARCHAR(36)  NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    resolved_at     TIMESTAMP,
    UNIQUE (idempotency_key, workspace_id)
);
CREATE INDEX idx_approvals_workspace ON approval_requests(workspace_id);
CREATE INDEX idx_approvals_workspace_status ON approval_requests(workspace_id, status);

CREATE TABLE audit_entries (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id        UUID         REFERENCES assets(id),
    user_id         UUID         NOT NULL REFERENCES users(id),
    action          VARCHAR(50)  NOT NULL,
    description     TEXT,
    hash            VARCHAR(64)  NOT NULL,
    previous_hash   VARCHAR(64)  NOT NULL,
    workspace_id    VARCHAR(36)  NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_audit_workspace ON audit_entries(workspace_id);
CREATE INDEX idx_audit_workspace_created ON audit_entries(workspace_id, created_at);
CREATE INDEX idx_audit_asset ON audit_entries(asset_id, workspace_id);

CREATE TABLE notifications (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users(id),
    type            VARCHAR(30)  NOT NULL,
    title           VARCHAR(200) NOT NULL,
    body            TEXT,
    reference_id    UUID,
    read            BOOLEAN      NOT NULL DEFAULT FALSE,
    workspace_id    VARCHAR(36)  NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_notifications_user ON notifications(user_id, workspace_id);

CREATE TABLE refresh_tokens (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users(id),
    token_hash      VARCHAR(64)  NOT NULL,
    expires_at      TIMESTAMP    NOT NULL,
    revoked         BOOLEAN      NOT NULL DEFAULT FALSE,
    replaced_by     UUID         REFERENCES refresh_tokens(id) ON DELETE SET NULL,
    workspace_id    VARCHAR(36)  NOT NULL,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_refresh_tokens_hash ON refresh_tokens(token_hash);
CREATE INDEX idx_refresh_tokens_workspace ON refresh_tokens(workspace_id);

CREATE TABLE simulation_transfer_state (
    workspace_id                  VARCHAR(36) PRIMARY KEY,
    active_cycle                  BOOLEAN                NOT NULL DEFAULT FALSE,
    pending_generated_count       INTEGER                NOT NULL DEFAULT 0,
    reject_streak                 INTEGER                NOT NULL DEFAULT 0,
    next_emit_at                  TIMESTAMP WITH TIME ZONE,
    last_event_at                 TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_vm_reminder_at           TIMESTAMP WITH TIME ZONE,
    last_vm_actionable_count      INTEGER                NOT NULL DEFAULT 0,
    last_auditor_reminder_at      TIMESTAMP WITH TIME ZONE,
    last_auditor_actionable_count INTEGER                NOT NULL DEFAULT 0,
    last_custodian_reminder_at    TIMESTAMP WITH TIME ZONE,
    last_custodian_actionable_count INTEGER              NOT NULL DEFAULT 0
);
