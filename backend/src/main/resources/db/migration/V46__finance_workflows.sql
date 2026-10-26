ALTER TABLE transactions DROP CONSTRAINT IF EXISTS ck_transactions_type_amount_sign;
ALTER TABLE transactions ADD CONSTRAINT ck_transactions_type_amount_sign CHECK (
    type IS NULL OR
    (LOWER(type) IN ('income','expense','transfer','opening_balance') AND amount >= 0)
    OR (LOWER(type) IN ('loan_drawdown','loan_lending','loan_repayment','loan_collection') AND amount > 0)
    OR (LOWER(type) = 'adjustment' AND amount <> 0)
);

CREATE TABLE finance_books (
    user_id UUID PRIMARY KEY REFERENCES users(id),
    version BIGINT NOT NULL DEFAULT 0,
    payload JSONB NOT NULL DEFAULT '{"loans":[],"cards":[],"reconciliations":[]}',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE finance_operations (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    command_key VARCHAR(120) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    receipt JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(user_id, command_key),
    UNIQUE(user_id, id)
);
CREATE TABLE finance_transaction_links (
    transaction_id UUID PRIMARY KEY REFERENCES transactions(id),
    user_id UUID NOT NULL REFERENCES users(id),
    operation_id UUID NOT NULL,
    FOREIGN KEY(user_id, operation_id) REFERENCES finance_operations(user_id, id)
);
CREATE INDEX idx_finance_links_user ON finance_transaction_links(user_id);
CREATE INDEX idx_finance_operations_user ON finance_operations(user_id, created_at);
