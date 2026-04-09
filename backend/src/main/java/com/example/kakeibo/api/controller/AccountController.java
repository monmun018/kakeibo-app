package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.accounts.AccountDtos.AccountResponse;
import com.example.kakeibo.api.contract.accounts.AccountDtos.AdjustBalanceRequest;
import com.example.kakeibo.api.contract.accounts.AccountDtos.CreateAccountRequest;
import com.example.kakeibo.api.contract.accounts.AccountDtos.UpdateAccountRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.AdjustBalanceCommand;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.CreateAccountCommand;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.DeleteAccountCommand;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.ListAccountsQuery;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.UpdateAccountCommand;
import com.example.kakeibo.contexts.accounts.domain.WalletAccount;
import com.example.kakeibo.platform.observability.MutationAction;
import java.util.UUID;

@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final WalletAccountApplicationService walletAccountApplicationService;

    public AccountController(WalletAccountApplicationService walletAccountApplicationService) {
        this.walletAccountApplicationService = walletAccountApplicationService;
    }

    @PostMapping
    @MutationAction("accounts.create")
    public ResponseEntity<AccountResponse> create(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody CreateAccountRequest request) {
        WalletAccount account = walletAccountApplicationService.create(new CreateAccountCommand(
                principal.id(),
                request.name(),
                request.type(),
                request.currency(),
                request.icon(),
                request.color(),
                request.startingBalance()));
        return ResponseEntity.ok(toResponse(account));
    }

    @GetMapping
    public ResponseEntity<List<AccountResponse>> list(@AuthenticationPrincipal UserPrincipal principal) {
        List<AccountResponse> accounts = walletAccountApplicationService.listByUser(new ListAccountsQuery(principal.id())).stream()
                .map(this::toResponse)
                .toList();
        return ResponseEntity.ok(accounts);
    }

    @PatchMapping("/{id}")
    @MutationAction("accounts.update")
    public ResponseEntity<AccountResponse> update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateAccountRequest request) {
        WalletAccount account = walletAccountApplicationService.update(new UpdateAccountCommand(
                principal.id(),
                id,
                request.name(),
                request.type(),
                request.currency(),
                request.icon(),
                request.color(),
                request.startingBalance()));
        return ResponseEntity.ok(toResponse(account));
    }

    @PostMapping("/{id}/adjust-balance")
    @MutationAction("accounts.adjust_balance")
    public ResponseEntity<AccountResponse> adjustBalance(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") UUID id,
            @Valid @RequestBody AdjustBalanceRequest request) {
        WalletAccount account = walletAccountApplicationService.adjustBalance(new AdjustBalanceCommand(
                principal.id(),
                id,
                request.targetBalance(),
                request.note()));
        return ResponseEntity.ok(toResponse(account));
    }

    @PostMapping("/{id}/delete")
    @MutationAction("accounts.delete")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        walletAccountApplicationService.delete(new DeleteAccountCommand(principal.id(), id));
        return ResponseEntity.noContent().build();
    }

    private AccountResponse toResponse(WalletAccount walletAccount) {
        String icon = walletAccount.icon() != null && !walletAccount.icon().isBlank() ? walletAccount.icon() : "wallet";
        String color = walletAccount.color() != null && !walletAccount.color().isBlank() ? walletAccount.color() : "#0ea5e9";
        return new AccountResponse(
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
                walletAccount.updatedAt());
    }
}
