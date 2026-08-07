package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import kakeibo.contexts.ledger.account.application.WalletAccountApplicationService;
import kakeibo.contexts.ledger.account.application.WalletAccountApplicationService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NetWorthQueryHandler {

  private final WalletAccountApplicationService walletAccountApplicationService;
  private final IdentityUserAccessPort identityUserAccessPort;
  private final FxConversionService fxConversionService;

  public NetWorthQueryHandler(
      WalletAccountApplicationService walletAccountApplicationService,
      IdentityUserAccessPort identityUserAccessPort,
      FxConversionService fxConversionService) {
    this.walletAccountApplicationService = walletAccountApplicationService;
    this.identityUserAccessPort = identityUserAccessPort;
    this.fxConversionService = fxConversionService;
  }

  @Transactional(readOnly = true)
  public NetWorthResult handle(UUID userId) {
    IdentityUser user =
        identityUserAccessPort
            .findById(userId)
            .orElseThrow(() -> new NotFoundException("User not found"));
    String baseCurrency =
        user.baseCurrency() != null && !user.baseCurrency().isBlank()
            ? user.baseCurrency().trim().toUpperCase()
            : fxConversionService.baseCurrency();

    List<WalletAccount> accounts =
        walletAccountApplicationService.listByUser(new ListAccountsQuery(userId));
    BigDecimal total = BigDecimal.ZERO;
    List<NetWorthResult.AccountBalance> items = new ArrayList<>(accounts.size());
    for (WalletAccount account : accounts) {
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
    return new NetWorthResult(baseCurrency, total, items);
  }
}
