package kakeibo.contexts.imports.mufg.application;

import java.util.UUID;

/** Outcome of resetting a Ledger transaction back to its immutable MUFG CSV source snapshot. */
public record MufgResetResult(UUID transactionId, String message) {}
