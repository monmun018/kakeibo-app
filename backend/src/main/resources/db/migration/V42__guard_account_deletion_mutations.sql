-- Reject stale account/transaction writes instead of overwriting archive, balance or origin state.
ALTER TABLE accounts ADD COLUMN row_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE transactions ADD COLUMN row_version BIGINT NOT NULL DEFAULT 0;

-- Keep provenance internally consistent on all write paths, including restore.
ALTER TABLE transactions ADD CONSTRAINT chk_transactions_origin_shape CHECK (
  (origin_kind = 'regular' AND origin_account_id IS NULL AND origin_account_name IS NULL
    AND origin_transfer_direction IS NULL AND origin_operation_id IS NULL AND origin_converted_at IS NULL)
  OR
  (origin_kind = 'account_deletion_transfer' AND origin_account_id IS NOT NULL
    AND origin_account_name IS NOT NULL AND origin_transfer_direction IS NOT NULL
    AND origin_operation_id IS NOT NULL AND origin_converted_at IS NOT NULL
    AND to_account_id IS NULL AND category_id IS NULL
    AND ((type = 'income' AND origin_transfer_direction = 'in')
      OR (type = 'expense' AND origin_transfer_direction = 'out')))
);
