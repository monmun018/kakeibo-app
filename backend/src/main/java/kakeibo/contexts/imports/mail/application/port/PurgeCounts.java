package kakeibo.contexts.imports.mail.application.port;

/** Counts returned after a retention purge without exposing deleted content. */
public record PurgeCounts(
    int runs, int verificationSessions, int messages, int discardedCandidates) {}
