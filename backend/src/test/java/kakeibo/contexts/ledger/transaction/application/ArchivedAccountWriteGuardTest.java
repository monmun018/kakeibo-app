package kakeibo.contexts.ledger.transaction.application;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountArchivedException;
import kakeibo.contexts.ledger.account.application.AccountBalanceUpdater;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.TransactionRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.ledger.transaction.domain.TransactionWriteFactRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ArchivedAccountWriteGuardTest {
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final TransactionWriteFactRepository writeFacts =
            mock(TransactionWriteFactRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final TransactionSourceRepository sources = mock(TransactionSourceRepository.class);
    private final AccountBalanceUpdater balances = mock(AccountBalanceUpdater.class);
    private final TransactionCommandLog commandLog = mock(TransactionCommandLog.class);
    private final TransactionEvents events = mock(TransactionEvents.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-05T00:00:00Z"), ZoneOffset.UTC);
    private final UuidGenerator ids = mock(UuidGenerator.class);

    private TransactionCommandService service;

    private final UUID userId = UUID.randomUUID();
    private final UUID activeAccountId = UUID.randomUUID();
    private final UUID archivedAccountId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service =
                new TransactionCommandService(
                        accounts,
                        categories,
                        writeFacts,
                        transactions,
                        sources,
                        balances,
                        commandLog,
                        events,
                        clock,
                        ids);
    }

    @Test
    void recordEntryRejectsArchivedAccount() {
        WalletAccount archived = account(archivedAccountId, OffsetDateTime.now());
        when(accounts.requireOwned(userId, archivedAccountId)).thenReturn(archived);
        when(commandLog.normalizeCommandKey("cmd-1")).thenReturn("cmd-1");

        RecordEntryCommand command =
                new RecordEntryCommand(
                        userId,
                        "cmd-1",
                        archivedAccountId,
                        null,
                        TransactionType.EXPENSE,
                        new BigDecimal("10000"),
                        Currency.VND,
                        LocalDate.now(),
                        "Lunch");

        assertThatThrownBy(() -> service.recordEntry(command))
                .isInstanceOf(AccountArchivedException.class);
    }

    @Test
    void recordTransferRejectsArchivedFromAccount() {
        WalletAccount archived = account(archivedAccountId, OffsetDateTime.now());
        WalletAccount active = account(activeAccountId, null);
        when(accounts.requireOwned(userId, archivedAccountId)).thenReturn(archived);
        when(accounts.requireOwned(userId, activeAccountId)).thenReturn(active);
        when(commandLog.normalizeCommandKey("cmd-transfer")).thenReturn("cmd-transfer");

        RecordTransferCommand command =
                new RecordTransferCommand(
                        userId,
                        "cmd-transfer",
                        archivedAccountId,
                        activeAccountId,
                        new BigDecimal("50000"),
                        LocalDate.now(),
                        "Transfer");

        assertThatThrownBy(() -> service.recordTransfer(command))
                .isInstanceOf(AccountArchivedException.class);
    }

    @Test
    void recordTransferRejectsArchivedToAccount() {
        WalletAccount archived = account(archivedAccountId, OffsetDateTime.now());
        WalletAccount active = account(activeAccountId, null);
        when(accounts.requireOwned(userId, activeAccountId)).thenReturn(active);
        when(accounts.requireOwned(userId, archivedAccountId)).thenReturn(archived);
        when(commandLog.normalizeCommandKey("cmd-transfer")).thenReturn("cmd-transfer");

        RecordTransferCommand command =
                new RecordTransferCommand(
                        userId,
                        "cmd-transfer",
                        activeAccountId,
                        archivedAccountId,
                        new BigDecimal("50000"),
                        LocalDate.now(),
                        "Transfer");

        assertThatThrownBy(() -> service.recordTransfer(command))
                .isInstanceOf(AccountArchivedException.class);
    }

    @Test
    void updateEntryRejectsWhenCurrentAccountArchived() {
        UUID txnId = UUID.randomUUID();
        Transaction txn =
                Transaction.recordEntry(
                        txnId,
                        userId,
                        archivedAccountId,
                        null,
                        null,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("10000"), Currency.VND),
                        Currency.VND,
                        LocalDate.now(),
                        null,
                        "note",
                        PostingStatus.POSTED,
                        true,
                        OffsetDateTime.now());
        WalletAccount archived = account(archivedAccountId, OffsetDateTime.now());
        when(commandLog.normalizeCommandKey("cmd-upd")).thenReturn("cmd-upd");
        when(transactions.findActive(userId, txnId)).thenReturn(Optional.of(txn));
        when(accounts.requireOwned(userId, archivedAccountId)).thenReturn(archived);

        UpdateEntryCommand command =
                new UpdateEntryCommand(
                        userId,
                        "cmd-upd",
                        txnId,
                        archivedAccountId,
                        null,
                        null,
                        TransactionType.EXPENSE,
                        new BigDecimal("20000"),
                        Currency.VND,
                        LocalDate.now(),
                        "updated note",
                        false);

        assertThatThrownBy(() -> service.updateEntry(command))
                .isInstanceOf(AccountArchivedException.class);
    }

    @Test
    void deleteEntryRejectsWhenAccountArchived() {
        UUID txnId = UUID.randomUUID();
        Transaction txn =
                Transaction.recordEntry(
                        txnId,
                        userId,
                        archivedAccountId,
                        null,
                        null,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("10000"), Currency.VND),
                        Currency.VND,
                        LocalDate.now(),
                        null,
                        "note",
                        PostingStatus.POSTED,
                        true,
                        OffsetDateTime.now());
        WalletAccount archived = account(archivedAccountId, OffsetDateTime.now());
        when(commandLog.normalizeCommandKey("cmd-del")).thenReturn("cmd-del");
        when(transactions.findActive(userId, txnId)).thenReturn(Optional.of(txn));
        when(accounts.requireOwned(userId, archivedAccountId)).thenReturn(archived);

        DeleteEntryCommand command = new DeleteEntryCommand(userId, "cmd-del", txnId);

        assertThatThrownBy(() -> service.deleteEntry(command))
                .isInstanceOf(AccountArchivedException.class);
    }

    private WalletAccount account(UUID accountId, OffsetDateTime archivedAt) {
        return new WalletAccount(
                accountId,
                userId,
                "Account",
                AccountType.CASH,
                Currency.VND,
                "wallet",
                "#0ea5e9",
                BigDecimal.ZERO,
                LocalDate.of(2026, 1, 1),
                new BigDecimal("100000"),
                OffsetDateTime.parse("2026-01-01T00:00:00Z"),
                OffsetDateTime.parse("2026-01-01T00:00:00Z"),
                null,
                archivedAt);
    }
}
