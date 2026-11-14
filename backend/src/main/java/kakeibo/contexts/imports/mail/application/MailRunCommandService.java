package kakeibo.contexts.imports.mail.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Starts or reuses a user's active manual import run with a durable queue event. */
@Service
public class MailRunCommandService {
    private final MailRunRepository store;
    private final MailImportOutboxPort outbox;
    private final Clock clock;

    /** Creates the run command boundary with the system clock for direct callers. */
    public MailRunCommandService(MailRunRepository store, MailImportOutboxPort outbox) {
        this(store, outbox, Clock.systemUTC());
    }

    /**
     * Creates the run command boundary with a configurable clock for deterministic testing and
     * injection.
     */
    @Autowired
    public MailRunCommandService(MailRunRepository store, MailImportOutboxPort outbox, Clock clock) {
        this.store = store;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Creates a run and initial outbox row atomically, or returns an already active run. */
    @Transactional
    public CreateRunResult createOrReuseRun(UUID userId, MailImportRange range) {
        UUID active = store.findActiveRunId(userId).orElse(null);
        if (active != null) return new CreateRunResult(active, true);
        OffsetDateTime now = OffsetDateTime.now(clock);
        UUID runId = store.createQueuedRun(userId, range, now);
        outbox.appendInitialRunQueued(runId, userId, now);
        return new CreateRunResult(runId, false);
    }

    /** Consumer-facing result that exposes whether an existing active run was reused. */
    public record CreateRunResult(UUID runId, boolean reused) {}
}
