package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import java.time.Clock;
import java.time.OffsetDateTime;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailRunJpaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Terminalizes mail-import work whose authoritative run deadline elapsed before a worker can
 * finish.
 */
@Component
public class MailImportRunWatchdog {
    private final MailRunJpaRepository runs;
    private final Clock clock;

    public MailImportRunWatchdog(MailRunJpaRepository runs) {
        this(runs, Clock.systemUTC());
    }

    @Autowired
    MailImportRunWatchdog(MailRunJpaRepository runs, Clock clock) {
        this.runs = runs;
        this.clock = clock;
    }

    /**
     * Releases expired queued work as partial and stale running work as timed out in one atomic
     * update.
     *
     * <p>The status predicate is re-evaluated by the database while acquiring the row lock, so a
     * concurrent claim cannot be overwritten as queued.
     */
    @Scheduled(fixedDelayString = "${mail-import.watchdog-ms:60000}")
    @Transactional
    public void timeOutStaleRuns() {
        runs.terminalizeOverdueRuns(OffsetDateTime.now(clock));
    }
}
