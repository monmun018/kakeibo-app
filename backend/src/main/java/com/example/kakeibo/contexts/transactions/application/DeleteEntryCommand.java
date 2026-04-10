package com.example.kakeibo.contexts.transactions.application;

import java.util.UUID;

public record DeleteEntryCommand(
        UUID userId,
        String commandKey,
        UUID transactionId) {
}
