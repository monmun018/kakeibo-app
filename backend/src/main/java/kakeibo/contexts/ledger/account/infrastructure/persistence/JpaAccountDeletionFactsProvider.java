package kakeibo.contexts.ledger.account.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountDeletionFacts;
import kakeibo.contexts.ledger.account.application.AccountDeletionFactsProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implements deletion fact aggregation using optimized native database queries. */
@Component
public class JpaAccountDeletionFactsProvider implements AccountDeletionFactsProvider {

    private static final String TXN_COUNTS_SQL =
            """
      SELECT
          COUNT(CASE WHEN deleted_at IS NULL THEN 1 END) AS active_count,
          COUNT(CASE WHEN deleted_at IS NOT NULL THEN 1 END) AS soft_deleted_count,
          MAX(updated_at) AS max_updated_at
      FROM transactions
      WHERE user_id = :userId
        AND (account_id = :accountId OR to_account_id = :accountId)
            """;

    private static final String COUNTERPART_TRANSFERS_SQL =
            """
      SELECT
          CASE WHEN account_id = :accountId THEN to_account_id ELSE account_id END AS counterpart_id,
          COUNT(CASE WHEN account_id = :accountId THEN 1 END) AS outgoing_count,
          COALESCE(SUM(CASE WHEN account_id = :accountId THEN amount ELSE 0 END), 0) AS outgoing_amount,
          COUNT(CASE WHEN to_account_id = :accountId THEN 1 END) AS incoming_count,
          COALESCE(SUM(CASE WHEN to_account_id = :accountId THEN amount ELSE 0 END), 0) AS incoming_amount
      FROM transactions
      WHERE user_id = :userId
        AND deleted_at IS NULL
        AND type = 'transfer'
        AND (account_id = :accountId OR to_account_id = :accountId)
      GROUP BY 1
            """;

    private static final String RULES_COUNT_SQL =
            """
      SELECT COUNT(*)
      FROM bank_import_rules
      WHERE user_id = :userId
        AND (source_account_id = :accountId OR suggested_target_account_id = :accountId)
            """;

    private static final String CSV_SESSIONS_COUNT_SQL =
            """
      SELECT COUNT(*)
      FROM csv_import_sessions
      WHERE user_id = :userId
        AND target_account_id = :accountId
            """;

    // Each row contributes its full state so same-count edits and counterpart-only changes invalidate
    // preview.
    private static final String STATE_REVISION_SQL =
            """
      WITH related AS (
        SELECT * FROM transactions WHERE user_id = :userId
          AND (account_id = :accountId OR to_account_id = :accountId)
      ), state AS (
        SELECT 'account:' || to_jsonb(a)::text AS payload FROM accounts a
          WHERE a.user_id = :userId AND (a.id = :accountId
            OR a.id IN (SELECT account_id FROM related UNION SELECT to_account_id FROM related))
        UNION ALL SELECT 'transaction:' || to_jsonb(t)::text FROM related t
        UNION ALL SELECT 'source:' || to_jsonb(s)::text FROM transaction_source_metadata s
          WHERE s.transaction_id IN (SELECT id FROM related)
        UNION ALL SELECT 'rule:' || to_jsonb(r)::text FROM bank_import_rules r
          WHERE r.user_id = :userId AND (r.source_account_id = :accountId OR r.suggested_target_account_id = :accountId)
        UNION ALL SELECT 'csv:' || to_jsonb(c)::text FROM csv_import_sessions c
          WHERE c.user_id = :userId AND c.target_account_id = :accountId
        UNION ALL SELECT 'import:' || to_jsonb(i)::text FROM transaction_import_sessions i
          WHERE i.user_id = :userId AND i.account_id = :accountId
        UNION ALL SELECT 'mail:' || to_jsonb(m)::text FROM mail_import_candidates m
          WHERE m.user_id = :userId AND m.account_id = :accountId
        UNION ALL SELECT 'connection:' || to_jsonb(c)::text FROM mail_import_connections c
          WHERE c.user_id = :userId AND c.default_account_id = :accountId
      )
      SELECT md5(COALESCE(string_agg(payload, '|' ORDER BY payload), '')) FROM state
            """;

    private final EntityManager entityManager;

    /** Creates the fact provider with the injected JPA entity manager. */
    public JpaAccountDeletionFactsProvider(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public AccountDeletionFacts getFacts(UUID userId, UUID accountId) {
        // Step 1: Query active and soft-deleted transaction counts and latest transaction timestamp
        Query countsQuery = entityManager.createNativeQuery(TXN_COUNTS_SQL);
        countsQuery.setParameter("userId", userId);
        countsQuery.setParameter("accountId", accountId);
        Object[] countsRow = (Object[]) countsQuery.getSingleResult();

        long activeCount = countsRow[0] != null ? ((Number) countsRow[0]).longValue() : 0L;
        long softDeletedCount = countsRow[1] != null ? ((Number) countsRow[1]).longValue() : 0L;
        OffsetDateTime latestTxnUpdatedAt = null;
        if (countsRow[2] instanceof OffsetDateTime odt) {
            latestTxnUpdatedAt = odt;
        } else if (countsRow[2] instanceof java.sql.Timestamp ts) {
            latestTxnUpdatedAt = ts.toInstant().atOffset(ZoneOffset.UTC);
        }

        // Step 2: Query active transfers grouped by counterpart account
        Query transferQuery = entityManager.createNativeQuery(COUNTERPART_TRANSFERS_SQL);
        transferQuery.setParameter("userId", userId);
        transferQuery.setParameter("accountId", accountId);
        List<Object[]> transferRows = transferQuery.getResultList();

        List<AccountDeletionFacts.CounterpartTransferFact> counterpartTransfers = new ArrayList<>();
        long totalTransfersCount = 0L;
        for (Object[] row : transferRows) {
            UUID counterpartId = (UUID) row[0];
            int outCount = row[1] != null ? ((Number) row[1]).intValue() : 0;
            BigDecimal outAmount = row[2] != null ? (BigDecimal) row[2] : BigDecimal.ZERO;
            int inCount = row[3] != null ? ((Number) row[3]).intValue() : 0;
            BigDecimal inAmount = row[4] != null ? (BigDecimal) row[4] : BigDecimal.ZERO;

            totalTransfersCount += (outCount + inCount);
            counterpartTransfers.add(
                    new AccountDeletionFacts.CounterpartTransferFact(
                            counterpartId, outCount, outAmount, inCount, inAmount));
        }

        long directTransactionsCount = activeCount - totalTransfersCount;

        // Step 3: Query bank import rules referencing the account
        Query rulesQuery = entityManager.createNativeQuery(RULES_COUNT_SQL);
        rulesQuery.setParameter("userId", userId);
        rulesQuery.setParameter("accountId", accountId);
        long bankRulesCount = ((Number) rulesQuery.getSingleResult()).longValue();

        // Step 4: Query CSV import sessions targeting the account
        Query csvQuery = entityManager.createNativeQuery(CSV_SESSIONS_COUNT_SQL);
        csvQuery.setParameter("userId", userId);
        csvQuery.setParameter("accountId", accountId);
        long csvSessionsCount = ((Number) csvQuery.getSingleResult()).longValue();

        Query revisionQuery = entityManager.createNativeQuery(STATE_REVISION_SQL);
        revisionQuery.setParameter("userId", userId);
        revisionQuery.setParameter("accountId", accountId);
        String stateRevision = (String) revisionQuery.getSingleResult();

        return new AccountDeletionFacts(
                accountId,
                activeCount,
                softDeletedCount,
                directTransactionsCount,
                totalTransfersCount,
                bankRulesCount,
                csvSessionsCount,
                counterpartTransfers,
                latestTxnUpdatedAt,
                stateRevision);
    }
}
