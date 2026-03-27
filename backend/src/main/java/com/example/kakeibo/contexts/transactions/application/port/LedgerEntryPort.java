package com.example.kakeibo.contexts.transactions.application.port;

import com.example.kakeibo.contexts.transactions.domain.LedgerEntry;
import com.example.kakeibo.contexts.transactions.domain.PostedLedgerEntry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LedgerEntryPort {

    Optional<PostedLedgerEntry> findActiveEntry(UUID userId, UUID entryId);

    List<PostedLedgerEntry> findActiveTransferEntries(UUID userId, UUID transferGroupId);

    void saveNewEntries(List<LedgerEntry> entries);

    void saveEntry(PostedLedgerEntry entry);

    void saveEntries(List<PostedLedgerEntry> entries);
}
