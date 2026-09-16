package kakeibo.contexts.imports.mail.domain.run;

import java.time.OffsetDateTime;

/** Fixed inclusive/exclusive time bounds used when querying the central mailbox. */
public record ImportWindow(OffsetDateTime receivedAfter, OffsetDateTime receivedBefore) {}
