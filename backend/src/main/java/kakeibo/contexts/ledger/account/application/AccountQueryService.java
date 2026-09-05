package kakeibo.contexts.ledger.account.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Provides read-only access to user-owned account projections. */
@Service
public class AccountQueryService {

  private static final String DEFAULT_ICON = "wallet";
  private static final String DEFAULT_COLOR = "#0ea5e9";

  private final AccountRepository accounts;

  /** Creates the account query boundary. */
  public AccountQueryService(AccountRepository accounts) {
    this.accounts = accounts;
  }

  /** Returns account projections belonging to the queried user filtered by status. */
  @Transactional(readOnly = true)
  public List<AccountResult> listByUser(ListAccountsQuery query) {
    String status = query.status();
    List<WalletAccount> walletAccounts =
        (status == null || "all".equalsIgnoreCase(status))
            ? accounts.findByUserId(query.userId())
            : accounts.findByUserIdAndStatus(query.userId(), status);
    return walletAccounts.stream().map(AccountQueryService::toResult).toList();
  }

  /**
   * Applies default fallback styling and projects a WalletAccount domain aggregate to
   * AccountResult.
   */
  static AccountResult toResult(WalletAccount walletAccount) {
    String icon =
        walletAccount.icon() != null && !walletAccount.icon().isBlank()
            ? walletAccount.icon()
            : DEFAULT_ICON;
    String color =
        walletAccount.color() != null && !walletAccount.color().isBlank()
            ? walletAccount.color()
            : DEFAULT_COLOR;
    return new AccountResult(
        walletAccount.id(),
        walletAccount.userId(),
        walletAccount.name(),
        walletAccount.type(),
        walletAccount.currency(),
        icon,
        color,
        walletAccount.startingBalance(),
        walletAccount.startingBalanceAt(),
        walletAccount.currentBalance(),
        walletAccount.createdAt(),
        walletAccount.updatedAt(),
        walletAccount.provider(),
        walletAccount.archivedAt());
  }

  /** Identifies the user whose accounts are requested, with optional status filter. */
  public record ListAccountsQuery(UUID userId, String status) {
    public ListAccountsQuery(UUID userId) {
      this(userId, "all");
    }
  }

  /** Carries the immutable account read view shape exposed to API and reporting callers. */
  public record AccountResult(
      UUID id,
      UUID userId,
      String name,
      AccountType type,
      Currency currency,
      String icon,
      String color,
      BigDecimal startingBalance,
      LocalDate startingBalanceAt,
      BigDecimal currentBalance,
      OffsetDateTime createdAt,
      OffsetDateTime updatedAt,
      AccountProvider provider,
      OffsetDateTime archivedAt) {

    public AccountResult(
        UUID id,
        UUID userId,
        String name,
        AccountType type,
        Currency currency,
        String icon,
        String color,
        BigDecimal startingBalance,
        LocalDate startingBalanceAt,
        BigDecimal currentBalance,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        AccountProvider provider) {
      this(
          id,
          userId,
          name,
          type,
          currency,
          icon,
          color,
          startingBalance,
          startingBalanceAt,
          currentBalance,
          createdAt,
          updatedAt,
          provider,
          null);
    }

    public AccountResult(
        UUID id,
        UUID userId,
        String name,
        AccountType type,
        Currency currency,
        String icon,
        String color,
        BigDecimal startingBalance,
        LocalDate startingBalanceAt,
        BigDecimal currentBalance,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
      this(
          id,
          userId,
          name,
          type,
          currency,
          icon,
          color,
          startingBalance,
          startingBalanceAt,
          currentBalance,
          createdAt,
          updatedAt,
          null,
          null);
    }

    public Short providerCode() {
      return provider != null ? provider.code() : null;
    }
  }
}
