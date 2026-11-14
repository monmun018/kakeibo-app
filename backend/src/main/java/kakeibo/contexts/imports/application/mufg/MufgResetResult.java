package kakeibo.contexts.imports.application.mufg;

import java.util.UUID;

/** Outcome of resetting a Ledger transaction back to its immutable MUFG CSV source snapshot. */
public record MufgResetResult(UUID transactionId, String message) {}
