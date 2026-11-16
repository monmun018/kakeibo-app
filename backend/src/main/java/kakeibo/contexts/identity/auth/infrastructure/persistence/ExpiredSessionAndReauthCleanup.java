package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import kakeibo.contexts.identity.reauth.infrastructure.persistence.ReauthChallengeJpaRepository;
import kakeibo.contexts.identity.reauth.infrastructure.persistence.ReauthProofJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Periodically prunes expired re-auth challenges/proofs and expired or long-revoked session
 * families/devices in bounded batches while retaining generation history for active families.
 */
@Component
public class ExpiredSessionAndReauthCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredSessionAndReauthCleanup.class);

    private final RefreshTokenFamilyJpaRepository familyRepository;
    private final AuthDeviceJpaRepository deviceRepository;
    private final ReauthChallengeJpaRepository challengeRepository;
    private final ReauthProofJpaRepository proofRepository;
    private final Duration familyRetention;
    private final Duration reauthRetention;
    private final int batchSize;
    private final Clock clock;

    /** Creates the production cleanup job using configured retention and batch size. */
    @Autowired
    public ExpiredSessionAndReauthCleanup(
            RefreshTokenFamilyJpaRepository familyRepository,
            AuthDeviceJpaRepository deviceRepository,
            ReauthChallengeJpaRepository challengeRepository,
            ReauthProofJpaRepository proofRepository,
            @Value("${app.security.refresh-token.expired-family-retention-days:7}")
                    long familyRetentionDays,
            @Value("${app.security.refresh-token.cleanup-batch-size:500}") int batchSize) {
        this(
                familyRepository,
                deviceRepository,
                challengeRepository,
                proofRepository,
                Duration.ofDays(Math.max(1L, familyRetentionDays)),
                Duration.ofHours(1),
                Math.max(1, batchSize),
                Clock.systemUTC());
    }

    /** Creates the cleanup job with explicit retention and clock for deterministic tests. */
    ExpiredSessionAndReauthCleanup(
            RefreshTokenFamilyJpaRepository familyRepository,
            AuthDeviceJpaRepository deviceRepository,
            ReauthChallengeJpaRepository challengeRepository,
            ReauthProofJpaRepository proofRepository,
            Duration familyRetention,
            Duration reauthRetention,
            int batchSize,
            Clock clock) {
        this.familyRepository = familyRepository;
        this.deviceRepository = deviceRepository;
        this.challengeRepository = challengeRepository;
        this.proofRepository = proofRepository;
        this.familyRetention = familyRetention;
        this.reauthRetention = reauthRetention;
        this.batchSize = batchSize;
        this.clock = clock;
    }

    /** Deletes one bounded batch of expired auth artifacts beyond their retention cutoff. */
    @Scheduled(fixedDelayString = "${app.security.refresh-token.cleanup-delay-ms:60000}")
    @Transactional
    public CleanupCounts cleanupExpiredArtifacts() {
        Instant now = clock.instant();
        OffsetDateTime reauthCutoff = OffsetDateTime.ofInstant(now.minus(reauthRetention), ZoneOffset.UTC);
        OffsetDateTime familyCutoff = OffsetDateTime.ofInstant(now.minus(familyRetention), ZoneOffset.UTC);

        int challenges = challengeRepository.deleteExpiredBatch(reauthCutoff, batchSize);
        int proofs = proofRepository.deleteExpiredBatch(reauthCutoff, batchSize);
        int families = familyRepository.deleteExpiredBatch(familyCutoff, batchSize);
        int devices = deviceRepository.deleteOrphanedRevokedBatch(familyCutoff, batchSize);

        if (challenges > 0 || proofs > 0 || families > 0 || devices > 0) {
            log.info(
                    "Pruned expired auth artifacts challenges={} proofs={} families={} devices={}",
                    challenges,
                    proofs,
                    families,
                    devices);
        }
        return new CleanupCounts(challenges, proofs, families, devices);
    }

    /** Counts of deleted rows per auth table in one batch execution. */
    public record CleanupCounts(int challenges, int proofs, int families, int devices) {}
}
