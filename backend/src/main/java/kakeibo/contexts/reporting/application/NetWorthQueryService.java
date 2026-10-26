package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Query service for computing net worth breakdown across user accounts converted into base
 * currency.
 */
@Service
public class NetWorthQueryService {

  private FinancialPositionQuery financialPositions = user -> List.of();

  /** Includes obligation projections when running in the complete application. */
  @org.springframework.beans.factory.annotation.Autowired
  void financialPositions(FinancialPositionQuery positions) {
    this.financialPositions = positions;
  }

  private final AccountQueryService accountQueries;
  private final IdentityUserDirectory identityUserDirectory;
  private final FxConversionService fxConversionService;

  public NetWorthQueryService(
      AccountQueryService accountQueries,
      IdentityUserDirectory identityUserDirectory,
      FxConversionService fxConversionService) {
    this.accountQueries = accountQueries;
    this.identityUserDirectory = identityUserDirectory;
    this.fxConversionService = fxConversionService;
  }

  /**
   * Computes current net worth and per-account balances in user base currency.
   *
   * @param userId user identifier
   * @return net worth summary including total and per-account items
   */
  @Transactional(readOnly = true)
  public NetWorthResult netWorth(UUID userId) {
    IdentityUserView user =
        identityUserDirectory
            .findUserById(userId)
            .orElseThrow(() -> new NotFoundException("User not found"));
    String baseCurrency =
        user.baseCurrency() != null && !user.baseCurrency().isBlank()
            ? user.baseCurrency().trim().toUpperCase()
            : fxConversionService.baseCurrency();

    List<AccountResult> accounts = accountQueries.listByUser(new ListAccountsQuery(userId));
    BigDecimal total = BigDecimal.ZERO;
    List<NetWorthResult.AccountBalance> items = new ArrayList<>(accounts.size());
    for (AccountResult account : accounts) {
      BigDecimal balance =
          account.currentBalance() != null ? account.currentBalance() : BigDecimal.ZERO;
      BigDecimal balanceInBase =
          fxConversionService.convert(balance, account.currency().code(), baseCurrency);
      total = total.add(balanceInBase);
      items.add(
          new NetWorthResult.AccountBalance(
              account.id(),
              account.name(),
              account.type().name().toLowerCase(),
              account.currency().code(),
              account.icon(),
              account.color(),
              balance,
              balanceInBase));
    }
    for (FinancialPositionQuery.Position p : financialPositions.positions(userId)) {
      BigDecimal converted = fxConversionService.convert(p.balance(), p.currency(), baseCurrency);
      total = total.add(converted);
      items.add(
          new NetWorthResult.AccountBalance(
              p.id(),
              p.name(),
              p.type(),
              p.currency(),
              "wallet",
              "#64748b",
              p.balance(),
              converted));
    }
    return new NetWorthResult(baseCurrency, total, items);
  }
}
