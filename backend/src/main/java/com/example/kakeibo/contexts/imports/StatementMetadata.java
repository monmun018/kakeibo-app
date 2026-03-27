package com.example.kakeibo.contexts.imports;

import java.time.LocalDate;

public record StatementMetadata(
        String accountName,
        String accountLast4,
        String currency,
        LocalDate periodFrom,
        LocalDate periodTo,
        String sourceAppVersion,
        String rawTitle) {}
