CREATE TABLE monthly_currency_snapshots (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    snapshot_month DATE NOT NULL,
    currency VARCHAR(10) NOT NULL,
    income_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    expense_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    transfer_count BIGINT NOT NULL DEFAULT 0,
    transaction_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_monthly_currency_snapshot UNIQUE (user_id, snapshot_month, currency)
);

CREATE INDEX idx_monthly_currency_snapshots_user_month
    ON monthly_currency_snapshots (user_id, snapshot_month);

CREATE TABLE monthly_category_snapshots (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    snapshot_month DATE NOT NULL,
    currency VARCHAR(10) NOT NULL,
    category_id UUID NOT NULL REFERENCES categories (id),
    category_name VARCHAR(120) NOT NULL,
    category_type VARCHAR(40) NOT NULL,
    total_amount NUMERIC(18,2) NOT NULL DEFAULT 0,
    transaction_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_monthly_category_snapshot UNIQUE (user_id, snapshot_month, currency, category_id)
);

CREATE INDEX idx_monthly_category_snapshots_user_month
    ON monthly_category_snapshots (user_id, snapshot_month);
