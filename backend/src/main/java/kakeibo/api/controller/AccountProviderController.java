package kakeibo.api.controller;

import java.util.Arrays;
import java.util.List;
import kakeibo.api.contract.accounts.AccountProviderCatalogDto;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST boundary exposing the catalog of supported account providers, types, and currencies. */
@RestController
@RequestMapping("/account-providers")
public class AccountProviderController {

    /** Returns the full catalog of supported account providers and their allowed types/currencies. */
    @GetMapping
    public ResponseEntity<List<AccountProviderCatalogDto>> listProviders() {
        List<AccountProviderCatalogDto> list =
                Arrays.stream(AccountProvider.values())
                        .map(
                                p ->
                                        new AccountProviderCatalogDto(
                                                p.code(),
                                                p.key(),
                                                p.label(),
                                                p.allowedTypes().stream().map(t -> t.value()).toList(),
                                                p.allowedCurrencies().stream().map(c -> c.code()).toList()))
                        .toList();
        return ResponseEntity.ok(list);
    }
}
