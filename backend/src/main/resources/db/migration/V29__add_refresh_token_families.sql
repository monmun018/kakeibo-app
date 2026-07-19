CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE refresh_token_families (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    idle_expires_at TIMESTAMPTZ NOT NULL,
    absolute_expires_at TIMESTAMPTZ NOT NULL,
    last_rotated_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    revocation_reason VARCHAR(80),
    CONSTRAINT chk_refresh_family_idle_before_absolute
        CHECK (idle_expires_at <= absolute_expires_at),
    CONSTRAINT chk_refresh_family_absolute_after_creation
        CHECK (absolute_expires_at > created_at)
);

CREATE INDEX idx_refresh_token_families_user ON refresh_token_families(user_id);
CREATE INDEX idx_refresh_token_families_expiry
    ON refresh_token_families(idle_expires_at, absolute_expires_at);

CREATE TEMPORARY TABLE legacy_refresh_token_family_map (
    token_id UUID PRIMARY KEY,
    family_id UUID NOT NULL UNIQUE
) ON COMMIT DROP;

INSERT INTO legacy_refresh_token_family_map (token_id, family_id)
SELECT id, gen_random_uuid()
FROM refresh_tokens;

INSERT INTO refresh_token_families (
    id,
    user_id,
    created_at,
    idle_expires_at,
    absolute_expires_at,
    last_rotated_at,
    revoked_at,
    revocation_reason
)
SELECT
    family_map.family_id,
    legacy.user_id,
    legacy.created_at,
    LEAST(legacy.expires_at, CURRENT_TIMESTAMP + INTERVAL '24 hours'),
    legacy.expires_at,
    legacy.created_at,
    CASE WHEN legacy.revoked THEN CURRENT_TIMESTAMP ELSE NULL END,
    CASE WHEN legacy.revoked THEN 'legacy_revoked' ELSE NULL END
FROM refresh_tokens legacy
JOIN legacy_refresh_token_family_map family_map ON family_map.token_id = legacy.id;

ALTER TABLE refresh_tokens
    ADD COLUMN family_id UUID,
    ADD COLUMN token_hash CHAR(64),
    ADD COLUMN generation INTEGER,
    ADD COLUMN parent_token_id UUID,
    ADD COLUMN consumed_at TIMESTAMPTZ,
    ADD COLUMN revoked_at TIMESTAMPTZ,
    ADD COLUMN revocation_reason VARCHAR(80);

UPDATE refresh_tokens legacy
SET family_id = family_map.family_id,
    token_hash = encode(
        digest(convert_to('refresh-token:v1:' || legacy.token, 'UTF8'), 'sha256'),
        'hex'
    ),
    generation = 0,
    revoked_at = CASE WHEN legacy.revoked THEN CURRENT_TIMESTAMP ELSE NULL END,
    revocation_reason = CASE WHEN legacy.revoked THEN 'legacy_revoked' ELSE NULL END
FROM legacy_refresh_token_family_map family_map
WHERE family_map.token_id = legacy.id;

DROP INDEX IF EXISTS idx_refresh_tokens_user;
ALTER TABLE refresh_tokens
    DROP COLUMN token,
    DROP COLUMN revoked,
    ALTER COLUMN family_id SET NOT NULL,
    ALTER COLUMN token_hash SET NOT NULL,
    ALTER COLUMN generation SET NOT NULL,
    ADD CONSTRAINT fk_refresh_tokens_family
        FOREIGN KEY (family_id) REFERENCES refresh_token_families(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_refresh_tokens_parent
        FOREIGN KEY (parent_token_id) REFERENCES refresh_tokens(id),
    ADD CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash),
    ADD CONSTRAINT uq_refresh_tokens_family_generation UNIQUE (family_id, generation),
    ADD CONSTRAINT uq_refresh_tokens_parent UNIQUE (parent_token_id),
    ADD CONSTRAINT chk_refresh_tokens_generation_nonnegative CHECK (generation >= 0);

CREATE INDEX idx_refresh_tokens_user ON refresh_tokens(user_id);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens(family_id);
CREATE INDEX idx_refresh_tokens_active
    ON refresh_tokens(family_id, generation)
    WHERE consumed_at IS NULL AND revoked_at IS NULL;

CREATE TABLE refresh_rotation_requests (
    request_id UUID PRIMARY KEY,
    consumed_token_id UUID NOT NULL,
    family_id UUID NOT NULL,
    key_version VARCHAR(40) NOT NULL,
    nonce BYTEA NOT NULL,
    ciphertext BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_refresh_rotation_consumed_token
        FOREIGN KEY (consumed_token_id) REFERENCES refresh_tokens(id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_rotation_family
        FOREIGN KEY (family_id) REFERENCES refresh_token_families(id) ON DELETE CASCADE,
    CONSTRAINT uq_refresh_rotation_consumed_token UNIQUE (consumed_token_id),
    CONSTRAINT chk_refresh_rotation_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_refresh_rotation_requests_expiry ON refresh_rotation_requests(expires_at);
CREATE INDEX idx_refresh_rotation_requests_family ON refresh_rotation_requests(family_id);

CREATE TABLE auth_security_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID REFERENCES refresh_token_families(id) ON DELETE SET NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    event_type VARCHAR(80) NOT NULL,
    reason VARCHAR(120),
    correlation_id VARCHAR(120),
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_auth_security_events_family ON auth_security_events(family_id, occurred_at);
CREATE INDEX idx_auth_security_events_user ON auth_security_events(user_id, occurred_at);
