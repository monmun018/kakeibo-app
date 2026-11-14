package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages distributed lease fencing, heartbeats, and retry progression for asynchronous receipt
 * processing runs.
 */
@Service
public class ReceiptRunLeaseManager {

    private static final int LEASE_DURATION_SECONDS = 90;

    private final JdbcTemplate jdbcTemplate;
    private final ReceiptRepository receiptRepo;
    private final ReceiptRunRepository runRepo;

    public ReceiptRunLeaseManager(
            JdbcTemplate jdbcTemplate, ReceiptRepository receiptRepo, ReceiptRunRepository runRepo) {
        this.jdbcTemplate = jdbcTemplate;
        this.receiptRepo = receiptRepo;
        this.runRepo = runRepo;
    }

    /**
     * Atomically claims an unexpired or unassigned run lease for the specified active run of a
     * processing receipt.
     *
     * @param receiptId unique receipt identifier
     * @param expectedRunId optional expected run identifier, or null to match any active run
     * @param leaseToken unique lease token identifying the claimant worker instance
     * @return {@code true} if the lease was acquired; {@code false} otherwise
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryClaimRun(UUID receiptId, UUID expectedRunId, String leaseToken) {
        // Step 1: Execute atomic conditional update claiming the active run
        if (expectedRunId != null) {
            String sql =
                    """
                    UPDATE receipt_runs
                    SET lease_token = ?,
                            lease_expires_at = NOW() + INTERVAL '90 seconds',
                            last_heartbeat_at = NOW(),
                            state = 'RUNNING'
                    WHERE id = (
                            SELECT active_run_id
                            FROM receipts
                            WHERE id = ? AND state = 'PROCESSING'
                    )
                    AND id = ?
                    AND state IN ('QUEUED', 'RUNNING')
                    AND (lease_expires_at IS NULL OR lease_expires_at < NOW())
                    """;
            int updatedRows = jdbcTemplate.update(sql, leaseToken, receiptId, expectedRunId);
            return updatedRows > 0;
        }

        String sql =
                """
                UPDATE receipt_runs
                SET lease_token = ?,
                        lease_expires_at = NOW() + INTERVAL '90 seconds',
                        last_heartbeat_at = NOW(),
                        state = 'RUNNING'
                WHERE id = (
                        SELECT active_run_id
                        FROM receipts
                        WHERE id = ? AND state = 'PROCESSING'
                )
                AND state IN ('QUEUED', 'RUNNING')
                AND (lease_expires_at IS NULL OR lease_expires_at < NOW())
                """;
        int updatedRows = jdbcTemplate.update(sql, leaseToken, receiptId);
        return updatedRows > 0;
    }

    /**
     * Atomically claims an unexpired or unassigned run lease for the currently active run of a
     * processing receipt.
     *
     * @param receiptId unique receipt identifier
     * @param leaseToken unique lease token identifying the claimant worker instance
     * @return {@code true} if the lease was acquired; {@code false} otherwise
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryClaimRun(UUID receiptId, String leaseToken) {
        return tryClaimRun(receiptId, null, leaseToken);
    }

    /**
     * Attempts to claim the active run lease and returns the claimed run entity if successful.
     *
     * @param receiptId unique receipt identifier
     * @param leaseToken unique lease token identifying the claimant worker instance
     * @return optional containing the claimed {@link ReceiptRun}, or empty if claim failed
     */
    @Transactional
    public Optional<ReceiptRun> claimActiveRun(UUID receiptId, String leaseToken) {
        boolean claimed = tryClaimRun(receiptId, leaseToken);
        if (!claimed) {
            return Optional.empty();
        }
        return receiptRepo.findById(receiptId).flatMap(r -> runRepo.findById(r.getActiveRunId()));
    }

    /**
     * Extends the lease duration of a currently running run by 90 seconds if the lease is valid and
     * not yet expired.
     *
     * @param receiptId unique receipt identifier
     * @param leaseToken lease token of the currently executing worker
     * @return {@code true} if renewed; {@code false} if expired, superseded, or invalid
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean heartbeat(UUID receiptId, String leaseToken) {
        // Step 1: Verify and renew lease atomically
        String sql =
                """
                UPDATE receipt_runs
                SET last_heartbeat_at = NOW(),
                        lease_expires_at = NOW() + INTERVAL '90 seconds'
                WHERE receipt_id = ?
                    AND lease_token = ?
                    AND state = 'RUNNING'
                    AND lease_expires_at > NOW()
                    AND id = (SELECT active_run_id FROM receipts WHERE id = ? AND state = 'PROCESSING')
                """;
        int updatedRows = jdbcTemplate.update(sql, receiptId, leaseToken, receiptId);
        return updatedRows > 0;
    }

    /**
     * Selectively updates the execution stage of an active run under lease fence without altering
     * lease expiration timestamps.
     *
     * @param receiptId unique receipt identifier
     * @param runId active run identifier
     * @param leaseToken active lease token
     * @param stage target execution stage
     * @return {@code true} if stage updated under valid lease; {@code false} if lease lost or
     *     superseded
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean updateRunStage(
            UUID receiptId, UUID runId, String leaseToken, ReceiptRunStage stage) {
        String sql =
                """
                UPDATE receipt_runs
                SET stage = ?,
                        updated_at = NOW()
                WHERE id = ?
                    AND receipt_id = ?
                    AND lease_token = ?
                    AND state = 'RUNNING'
                    AND lease_expires_at > NOW()
                    AND id = (SELECT active_run_id FROM receipts WHERE id = ? AND state = 'PROCESSING')
                """;
        int updatedRows =
                jdbcTemplate.update(sql, stage.name(), runId, receiptId, leaseToken, receiptId);
        return updatedRows > 0;
    }

    /**
     * Supersedes an expired or failed active run with a newly queued retry attempt.
     *
     * @param receiptId unique receipt identifier
     * @return the newly queued {@link ReceiptRun} instance
     */
    @Transactional
    public ReceiptRun supersedeWithRetryAttempt(UUID receiptId) {
        // Step 1: Load and validate receipt state
        Receipt receipt =
                receiptRepo
                        .findById(receiptId)
                        .orElseThrow(() -> new IllegalArgumentException("Receipt not found: " + receiptId));

        // Step 2: Expire existing active run if running/queued
        if (receipt.getActiveRunId() != null) {
            runRepo
                    .findById(receipt.getActiveRunId())
                    .ifPresent(
                            currentRun -> {
                                if (currentRun.getState() == ReceiptRunState.RUNNING
                                        || currentRun.getState() == ReceiptRunState.QUEUED) {
                                    currentRun.setState(ReceiptRunState.TIMED_OUT);
                                    currentRun.setFinishedAt(OffsetDateTime.now());
                                    currentRun.setUpdatedAt(OffsetDateTime.now());
                                    runRepo.save(currentRun);
                                }
                            });
        }

        // Step 3: Determine next attempt ordinal
        List<ReceiptRun> existingRuns = runRepo.findByReceiptIdOrderByAttemptDesc(receiptId);
        int nextAttempt = existingRuns.isEmpty() ? 1 : existingRuns.get(0).getAttempt() + 1;

        // Step 4: Create new queued run attempt
        OffsetDateTime now = OffsetDateTime.now();
        ReceiptRun newRun = new ReceiptRun();
        newRun.setId(UuidGenerator.nextUuid());
        newRun.setReceiptId(receiptId);
        newRun.setAttempt(nextAttempt);
        newRun.setState(ReceiptRunState.QUEUED);
        newRun.setStage(ReceiptRunStage.QUEUED);
        newRun.setStartedAt(now);
        newRun.setCreatedAt(now);
        newRun.setUpdatedAt(now);
        ReceiptRun savedRun = runRepo.save(newRun);

        // Step 5: Point receipt to the new active run
        receipt.setActiveRunId(savedRun.getId());
        receipt.setState(ReceiptState.PROCESSING);
        receipt.setUpdatedAt(now);
        receiptRepo.save(receipt);

        return savedRun;
    }
}
