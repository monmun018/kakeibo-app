package com.example.kakeibo.contexts.accounts.infrastructure;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.application.port.WalletAccountStorePort;
import com.example.kakeibo.contexts.accounts.domain.AccountType;
import com.example.kakeibo.contexts.accounts.domain.WalletAccount;
import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.AccountBalanceReadModelRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.LedgerEntryRepository;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class WalletAccountPersistenceAdapter implements WalletAccountStorePort {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AccountBalanceReadModelRepository accountBalanceReadModelRepository;

    public WalletAccountPersistenceAdapter(
            AccountRepository accountRepository,
            LedgerEntryRepository ledgerEntryRepository,
            AccountBalanceReadModelRepository accountBalanceReadModelRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.accountBalanceReadModelRepository = accountBalanceReadModelRepository;
    }

    @Transactional
    public WalletAccount create(
            UUID userId,
            String name,
            AccountType type,
            Currency currency,
            String icon,
            String color,
            OffsetDateTime now) {
        AccountEntity entity = new AccountEntity();
        UserEntity user = new UserEntity();
        user.setId(userId);
        entity.setUser(user);
        entity.setName(name);
        entity.setType(type.value());
        entity.setCurrency(currency.code());
        entity.setIcon(icon);
        entity.setColor(color);
        entity.setInitialBalance(BigDecimal.ZERO);
        entity.setBalanceSnapshot(BigDecimal.ZERO);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return WalletAccountMapper.toDomain(accountRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public WalletAccount requireOwned(UUID userId, UUID accountId) {
        AccountEntity entity = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (!entity.getUser().getId().equals(userId)) {
            throw new NotFoundException("Account not found");
        }
        return WalletAccountMapper.toDomain(entity);
    }

    @Transactional(readOnly = true)
    public WalletAccount requireById(UUID accountId) {
        return accountRepository.findById(accountId)
                .map(WalletAccountMapper::toDomain)
                .orElseThrow(() -> new NotFoundException("Account not found"));
    }

    @Transactional(readOnly = true)
    public List<WalletAccount> listByUser(UUID userId) {
        return accountRepository.findByUserId(userId).stream().map(WalletAccountMapper::toDomain).toList();
    }

    @Transactional
    public WalletAccount save(WalletAccount walletAccount) {
        AccountEntity entity = accountRepository.findById(walletAccount.id())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        WalletAccountMapper.copyToEntity(walletAccount, entity);
        return WalletAccountMapper.toDomain(accountRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public boolean hasLedgerEntries(UUID userId, UUID accountId) {
        return ledgerEntryRepository.existsByUserIdAndAccountId(userId, accountId);
    }

    @Transactional
    public long purgeSoftDeletedLedgerEntries(UUID userId, UUID accountId) {
        return ledgerEntryRepository.deleteSoftDeletedByUserIdAndAccountId(userId, accountId);
    }

    @Transactional
    public void deleteOwned(UUID userId, UUID accountId) {
        AccountEntity entity = accountRepository.findById(accountId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (!entity.getUser().getId().equals(userId)) {
            throw new NotFoundException("Account not found");
        }
        accountBalanceReadModelRepository.deleteByUserIdAndAccountId(userId, accountId);
        accountRepository.delete(entity);
    }
}
