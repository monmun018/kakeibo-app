package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes encrypted rotation replays after their idempotency window expires. */
@Component
public class ExpiredRefreshReplayCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredRefreshReplayCleanup.class);

    private final RefreshRotationRequestJpaRepository repository;
    private final Clock clock;

    /** Creates the production cleanup job using UTC wall-clock time. */
    @Autowired
    public ExpiredRefreshReplayCleanup(RefreshRotationRequestJpaRepository repository) {
        this(repository, Clock.systemUTC());
    }

    /** Creates the cleanup job with an explicit clock for expiry-boundary verification. */
    ExpiredRefreshReplayCleanup(RefreshRotationRequestJpaRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Deletes all replays whose eligibility window has ended and returns the deleted row count. */
    @Scheduled(fixedDelayString = "${app.security.refresh-token.cleanup-delay-ms:60000}")
    @Transactional
    public int deleteExpiredReplays() {
        int deleted =
                repository.deleteExpired(OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        if (deleted > 0) {
            log.info("Deleted expired refresh rotation replays count={}", deleted);
        }
        return deleted;
    }
}
