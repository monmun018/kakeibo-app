package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountBalanceUpdater;
import kakeibo.contexts.ledger.transaction.domain.BalanceImpact;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;

/** Updates the denormalized account balance projection from transaction balance impacts. */
@Component
public final class JpaAccountBalanceUpdater implements AccountBalanceUpdater {

    private final AccountJpaRepository accountRepository;

    /** Creates the projection updater over account JPA rows. */
    public JpaAccountBalanceUpdater(AccountJpaRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Override
    public void apply(BalanceImpact impact, OffsetDateTime updatedAt) {
        applyDelta(impact.accountId(), impact.accountDelta(), updatedAt);
        if (impact.counterAccountId() != null) {
            applyDelta(impact.counterAccountId(), impact.counterDelta(), updatedAt);
        }
    }

    /** Applies one side of an impact while preserving the existing missing-account contract. */
    private void applyDelta(UUID accountId, BigDecimal delta, OffsetDateTime updatedAt) {
        AccountEntity account =
                accountRepository
                        .findById(accountId)
                        .orElseThrow(() -> new NotFoundException("Account not found"));
        BigDecimal current =
                account.getCurrentBalance() != null ? account.getCurrentBalance() : BigDecimal.ZERO;
        BigDecimal next = current.add(delta);
        account.setCurrentBalance(next);
        account.setUpdatedAt(updatedAt);
        accountRepository.save(account);
    }
}
