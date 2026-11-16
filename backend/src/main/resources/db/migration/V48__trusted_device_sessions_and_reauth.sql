CREATE TABLE auth_devices (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    trusted BOOLEAN NOT NULL DEFAULT FALSE,
    browser_label VARCHAR(120) NOT NULL DEFAULT 'Unknown browser',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_active_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    revocation_reason VARCHAR(80)
);

CREATE INDEX idx_auth_devices_user_active
    ON auth_devices(user_id)
    WHERE revoked_at IS NULL;

INSERT INTO auth_devices (
    id,
    user_id,
    trusted,
    browser_label,
    created_at,
    last_active_at,
    revoked_at,
    revocation_reason
)
SELECT
    id,
    user_id,
    FALSE,
    'Legacy session',
    created_at,
    last_rotated_at,
    revoked_at,
    revocation_reason
FROM refresh_token_families;

ALTER TABLE refresh_token_families
    ADD COLUMN device_id UUID,
    ADD COLUMN trusted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN idle_ttl_seconds BIGINT NOT NULL DEFAULT 86400,
    ADD COLUMN absolute_ttl_seconds BIGINT NOT NULL DEFAULT 604800,
    ADD COLUMN rollover_window_seconds BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN browser_label VARCHAR(120),
    ADD COLUMN last_active_at TIMESTAMPTZ,
    ADD COLUMN successor_family_id UUID;

UPDATE refresh_token_families
SET device_id = id,
    browser_label = 'Legacy session',
    last_active_at = last_rotated_at;

ALTER TABLE refresh_token_families
    ALTER COLUMN device_id SET NOT NULL,
    ALTER COLUMN browser_label SET NOT NULL,
    ALTER COLUMN browser_label SET DEFAULT 'Unknown browser',
    ALTER COLUMN last_active_at SET NOT NULL,
    ALTER COLUMN last_active_at SET DEFAULT CURRENT_TIMESTAMP,
    ADD CONSTRAINT fk_refresh_token_families_device
        FOREIGN KEY (device_id) REFERENCES auth_devices(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_refresh_token_families_successor
        FOREIGN KEY (successor_family_id) REFERENCES refresh_token_families(id) ON DELETE SET NULL,
    ADD CONSTRAINT chk_refresh_family_idle_ttl_positive CHECK (idle_ttl_seconds > 0),
    ADD CONSTRAINT chk_refresh_family_absolute_ttl_positive CHECK (absolute_ttl_seconds > 0),
    ADD CONSTRAINT chk_refresh_family_rollover_nonnegative CHECK (rollover_window_seconds >= 0);

CREATE INDEX idx_refresh_token_families_device ON refresh_token_families(device_id);
CREATE INDEX idx_refresh_token_families_active_user
    ON refresh_token_families(user_id, device_id)
    WHERE revoked_at IS NULL;

CREATE TABLE reauth_challenges (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    family_id UUID NOT NULL REFERENCES refresh_token_families(id) ON DELETE CASCADE,
    action VARCHAR(64) NOT NULL,
    target_hash CHAR(64) NOT NULL,
    code_hash CHAR(64) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    invalidated_at TIMESTAMPTZ,
    CONSTRAINT chk_reauth_challenges_attempts
        CHECK (attempt_count >= 0 AND max_attempts > 0),
    CONSTRAINT chk_reauth_challenges_expiry
        CHECK (expires_at > created_at)
);

CREATE INDEX idx_reauth_challenges_lookup
    ON reauth_challenges(user_id, family_id, action, target_hash)
    WHERE verified_at IS NULL AND invalidated_at IS NULL;
CREATE INDEX idx_reauth_challenges_expiry ON reauth_challenges(expires_at);

CREATE TABLE reauth_proofs (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    family_id UUID NOT NULL REFERENCES refresh_token_families(id) ON DELETE CASCADE,
    action VARCHAR(64) NOT NULL,
    target_hash CHAR(64) NOT NULL,
    proof_hash CHAR(64) NOT NULL UNIQUE,
    method VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    CONSTRAINT chk_reauth_proofs_expiry
        CHECK (expires_at > created_at)
);

CREATE INDEX idx_reauth_proofs_expiry ON reauth_proofs(expires_at);
