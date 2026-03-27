package com.example.kakeibo.contexts.transactions.infrastructure.events;

import com.example.kakeibo.contexts.transactions.domain.EntryType;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.AccountBalanceReadModelEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.AccountBalanceReadModelRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelRepository;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerProjectionService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final TransactionReadModelRepository transactionReadModelRepository;
    private final AccountBalanceReadModelRepository accountBalanceReadModelRepository;
    private final AccountRepository accountRepository;

    public LedgerProjectionService(
            LedgerEntryRepository ledgerEntryRepository,
            TransactionReadModelRepository transactionReadModelRepository,
            AccountBalanceReadModelRepository accountBalanceReadModelRepository,
            AccountRepository accountRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.transactionReadModelRepository = transactionReadModelRepository;
        this.accountBalanceReadModelRepository = accountBalanceReadModelRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional
    public void rebuildTransactionProjection(UUID userId, UUID accountId) {
        transactionReadModelRepository.deleteByUserIdAndAccountId(userId, accountId);
        List<LedgerEntryEntity> visibleEntries = ledgerEntryRepository.findVisibleByUserIdAndAccountId(userId, accountId);
        List<TransactionReadModelEntity> projections = visibleEntries.stream()
                .map(this::toReadModel)
                .toList();
        if (!projections.isEmpty()) {
            transactionReadModelRepository.saveAll(projections);
        }
    }

    @Transactional
    public void rebuildBalanceProjection(UUID userId, UUID accountId) {
        List<LedgerEntryEntity> visibleEntries = ledgerEntryRepository.findVisibleByUserIdAndAccountId(userId, accountId);
        BigDecimal balance = visibleEntries.stream()
                .map(LedgerEntryEntity::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        AccountEntity account = accountRepository.findById(accountId).orElse(null);
        if (account == null || !account.getUser().getId().equals(userId)) {
            return;
        }

        AccountBalanceReadModelEntity readModel = accountBalanceReadModelRepository
                .findByUserIdAndAccountId(userId, accountId)
                .orElseGet(AccountBalanceReadModelEntity::new);
        readModel.setUserId(userId);
        readModel.setAccountId(accountId);
        readModel.setCurrency(account.getCurrency());
        readModel.setBalance(balance);
        readModel.setUpdatedAt(OffsetDateTime.now());
        accountBalanceReadModelRepository.save(readModel);

        account.setBalanceSnapshot(balance);
        account.setUpdatedAt(OffsetDateTime.now());
        accountRepository.save(account);
    }

    private TransactionReadModelEntity toReadModel(LedgerEntryEntity entry) {
        TransactionReadModelEntity read = new TransactionReadModelEntity();
        read.setEntryId(entry.getId());
        read.setUserId(entry.getUserId());
        read.setAccountId(entry.getAccountId());
        read.setCategoryId(entry.getCategoryId());

        EntryType entryType = EntryType.fromString(entry.getEntryType());
        ReadTransactionType type = entryType != null
                ? entryType.toReadType(entry.getAmount())
                : (entry.getAmount().signum() < 0 ? ReadTransactionType.EXPENSE : ReadTransactionType.INCOME);
        read.setType(type.value());
        read.setAmount(entry.getAmount());
        read.setCurrency(entry.getCurrency());
        read.setTxnDate(entry.getTxnDate());
        read.setNote(entry.getNote());
        read.setTransferGroupId(entry.getTransferGroupId());
        read.setCreatedAt(entry.getCreatedAt());
        return read;
    }
}
