package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;

/** Strict retention cutoffs for independently purged Mail Import data classes. */
public record RetentionCutoffs(
    OffsetDateTime runsBefore,
    OffsetDateTime verificationBefore,
    OffsetDateTime auditBefore,
    OffsetDateTime discardedBefore) {}
