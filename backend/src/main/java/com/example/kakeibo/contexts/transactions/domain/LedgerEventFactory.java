package com.example.kakeibo.contexts.transactions.domain;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class LedgerEventFactory {

    private LedgerEventFactory() {
    }

    public static LedgerDomainEvent entryRecorded(LedgerEntry entry) {
        return new LedgerDomainEvent(
                UUID.randomUUID(),
                "ENTRY_RECORDED",
                "ledger.entry.recorded",
                entry.userId(),
                entry.accountId(),
                OffsetDateTime.now(),
                Map.of(
                        "entries", List.of(serializeEntry(entry)),
                        "affectedAccountIds", List.of(entry.accountId().toString())));
    }

    public static LedgerDomainEvent transferRecorded(UUID userId, UUID aggregateId, List<LedgerEntry> entries) {
        List<String> accountIds = entries.stream().map(entry -> entry.accountId().toString()).distinct().toList();
        return new LedgerDomainEvent(
                UUID.randomUUID(),
                "TRANSFER_RECORDED",
                "ledger.transfer.recorded",
                userId,
                aggregateId,
                OffsetDateTime.now(),
                Map.of(
                        "entries", entries.stream().map(LedgerEventFactory::serializeEntry).toList(),
                        "affectedAccountIds", accountIds));
    }

    public static Map<String, Object> serializeEntry(LedgerEntry entry) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", entry.id().toString());
        payload.put("userId", entry.userId().toString());
        payload.put("accountId", entry.accountId().toString());
        payload.put("categoryId", entry.categoryId() != null ? entry.categoryId().toString() : null);
        payload.put("entryType", entry.entryType().name());
        payload.put("amount", entry.money().amount().toPlainString());
        payload.put("currency", entry.money().currencyCode());
        payload.put("txnDate", entry.txnDate().toString());
        payload.put("note", entry.note());
        payload.put("transferGroupId", entry.transferGroupId() != null ? entry.transferGroupId().toString() : null);
        payload.put("createdAt", entry.createdAt().toString());
        return payload;
    }
}
