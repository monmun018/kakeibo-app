package kakeibo.contexts.imports.application.mufg;

import java.util.UUID;

public record MufgResetResult(UUID transactionId, String message) {}
