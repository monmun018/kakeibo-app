package com.example.kakeibo.contexts.identity.infrastructure.external;

import com.example.kakeibo.contexts.identity.infrastructure.persistence.RefreshRotationRequestRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ExpiredRefreshReplayCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredRefreshReplayCleanup.class);

    private final RefreshRotationRequestRepository repository;
    private final Clock clock;

    @Autowired
    public ExpiredRefreshReplayCleanup(RefreshRotationRequestRepository repository) {
        this(repository, Clock.systemUTC());
    }

    ExpiredRefreshReplayCleanup(RefreshRotationRequestRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.security.refresh-token.cleanup-delay-ms:60000}")
    @Transactional
    public int deleteExpiredReplays() {
        int deleted = repository.deleteExpired(OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        if (deleted > 0) {
            log.info("Deleted expired refresh rotation replays count={}", deleted);
        }
        return deleted;
    }
}
