package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.accounts.AccountDtos.AccountDeletionOperationResponse;
import kakeibo.api.contract.accounts.AccountDtos.AccountDeletionPreviewResponse;
import kakeibo.api.contract.accounts.AccountDtos.AccountResponse;
import kakeibo.api.contract.accounts.AccountDtos.AdjustBalanceRequest;
import kakeibo.api.contract.accounts.AccountDtos.AffectedWalletResponse;
import kakeibo.api.contract.accounts.AccountDtos.CreateAccountRequest;
import kakeibo.api.contract.accounts.AccountDtos.DeleteAccountRequest;
import kakeibo.api.contract.accounts.AccountDtos.UpdateAccountRequest;
import kakeibo.api.mapper.AccountTypeMapper;
import kakeibo.api.mapper.CurrencyMapper;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountCommandService.AdjustBalanceCommand;
import kakeibo.contexts.ledger.account.application.AccountCommandService.CreateAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountCommandService.DeleteAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountCommandService.UpdateAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountDeletionCommandService;
import kakeibo.contexts.ledger.account.application.AccountDeletionOperationResult;
import kakeibo.contexts.ledger.account.application.AccountDeletionPreview;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.application.DeleteAccountWithPolicyCommand;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated REST boundary for creating, updating, archiving, adjusting balances, and deleting
 * user-owned ledger accounts.
 */
@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountCommandService accountCommands;
    private final AccountDeletionCommandService accountDeletionCommands;
    private final AccountQueryService accountQueries;

    /** Creates the account controller backed by account command, safe-deletion, and query services. */
    public AccountController(
            AccountCommandService accountCommands,
            AccountDeletionCommandService accountDeletionCommands,
            AccountQueryService accountQueries) {
        this.accountCommands = accountCommands;
        this.accountDeletionCommands = accountDeletionCommands;
        this.accountQueries = accountQueries;
    }

    @PostMapping
    @MutationAction("accounts.create")
    public ResponseEntity<AccountResponse> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateAccountRequest request) {
        WalletAccount account =
                accountCommands.create(
                        new CreateAccountCommand(
                                principal.id(),
                                request.name(),
                                AccountTypeMapper.toDomain(request.type()),
                                CurrencyMapper.toDomain(request.currency()),
                                request.icon(),
                                request.color(),
                                request.startingBalance(),
                                request.providerCode() != null
                                        ? AccountProvider.fromCode(request.providerCode())
                                        : null));
        return ResponseEntity.ok(toResponse(account));
    }

    @GetMapping
    public ResponseEntity<List<AccountResponse>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @org.springframework.web.bind.annotation.RequestParam(value = "status", defaultValue = "all")
                    String status) {
        List<AccountResponse> accounts =
                accountQueries.listByUser(new ListAccountsQuery(principal.id(), status)).stream()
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
        WalletAccount account =
                accountCommands.update(
                        new UpdateAccountCommand(
                                principal.id(),
                                id,
                                request.name(),
                                AccountTypeMapper.toDomain(request.type()),
                                CurrencyMapper.toDomain(request.currency()),
                                request.icon(),
                                request.color(),
                                request.startingBalance(),
                                request.providerCode() != null
                                        ? AccountProvider.fromCode(request.providerCode())
                                        : null,
                                request.providerCodeSpecified()));
        return ResponseEntity.ok(toResponse(account));
    }

    @PostMapping("/{id}/adjust-balance")
    @MutationAction("accounts.adjust_balance")
    public ResponseEntity<AccountResponse> adjustBalance(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") UUID id,
            @Valid @RequestBody AdjustBalanceRequest request) {
        WalletAccount account =
                accountCommands.adjustBalance(
                        new AdjustBalanceCommand(principal.id(), id, request.targetBalance(), request.note()));
        return ResponseEntity.ok(toResponse(account));
    }

    @PostMapping("/{id}/archive")
    @MutationAction("accounts.archive")
    public ResponseEntity<AccountResponse> archive(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        WalletAccount account =
                accountCommands.archive(
                        new AccountCommandService.ArchiveAccountCommand(principal.id(), id));
        return ResponseEntity.ok(toResponse(account));
    }

    @PostMapping("/{id}/unarchive")
    @MutationAction("accounts.unarchive")
    public ResponseEntity<AccountResponse> unarchive(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        WalletAccount account =
                accountCommands.unarchive(
                        new AccountCommandService.UnarchiveAccountCommand(principal.id(), id));
        return ResponseEntity.ok(toResponse(account));
    }

    @GetMapping("/{id}/deletion-preview")
    public ResponseEntity<AccountDeletionPreviewResponse> getDeletionPreview(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        AccountDeletionPreview preview = accountQueries.getDeletionPreview(principal.id(), id);
        return ResponseEntity.ok(toPreviewResponse(preview));
    }

    @GetMapping("/deletion-operations/{operationId}")
    public ResponseEntity<AccountDeletionOperationResponse> getDeletionOperation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("operationId") UUID operationId) {
        AccountDeletionOperationResult result =
                accountQueries.getDeletionOperation(principal.id(), operationId);
        return ResponseEntity.ok(toOperationResponse(result));
    }

    @PostMapping("/{id}/delete")
    @MutationAction("accounts.delete")
    public ResponseEntity<?> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") UUID id,
            @RequestBody(required = false) DeleteAccountRequest request) {
        if (request != null) {
            AccountDeletionOperationResult result =
                    accountDeletionCommands.deleteAccountWithPolicy(
                            new DeleteAccountWithPolicyCommand(
                                    principal.id(),
                                    id,
                                    request.idempotencyKey(),
                                    request.transferPolicy(),
                                    request.previewRevision(),
                                    request.confirmationAccountName(),
                                    request.backupJobId(),
                                    request.backupAcknowledged(),
                                    request.backupSkipped(),
                                    request.operationId()));
            return ResponseEntity.ok(toOperationResponse(result));
        }
        accountCommands.delete(new DeleteAccountCommand(principal.id(), id));
        return ResponseEntity.noContent().build();
    }

    private AccountDeletionOperationResponse toOperationResponse(
            AccountDeletionOperationResult result) {
        return new AccountDeletionOperationResponse(
                result.operationId(),
                result.accountId(),
                result.transferPolicy(),
                result.convertedTransfersCount(),
                result.deletedTransfersCount(),
                result.purgedTransactionsCount(),
                result.affectedCounterpartAccountIds(),
                result.completedAt());
    }

    private AccountDeletionPreviewResponse toPreviewResponse(AccountDeletionPreview preview) {

        List<AffectedWalletResponse> affected =
                preview.affectedWallets().stream()
                        .map(
                                w ->
                                        new AffectedWalletResponse(
                                                w.counterpartAccountId(),
                                                w.counterpartAccountName(),
                                                CurrencyMapper.toDto(w.currency()),
                                                w.currentBalance(),
                                                w.outgoingTransfersCount(),
                                                w.incomingTransfersCount(),
                                                w.preserveCounterpartSimulatedBalance(),
                                                w.deleteRelatedSimulatedBalance(),
                                                w.isArchived()))
                        .toList();

        return new AccountDeletionPreviewResponse(
                preview.accountId(),
                preview.accountName(),
                CurrencyMapper.toDto(preview.currency()),
                preview.currentBalance(),
                preview.activeTransactionsCount(),
                preview.softDeletedTransactionsCount(),
                preview.directTransactionsCount(),
                preview.transfersCount(),
                preview.bankImportRulesCount(),
                preview.csvImportSessionsCount(),
                affected,
                preview.previewRevision(),
                preview.eligiblePolicies(),
                preview.blockers());
    }

    private AccountResponse toResponse(AccountResult account) {
        return new AccountResponse(
                account.id(),
                account.userId(),
                account.name(),
                AccountTypeMapper.toDto(account.type()),
                CurrencyMapper.toDto(account.currency()),
                account.icon(),
                account.color(),
                account.startingBalance(),
                account.startingBalanceAt(),
                account.currentBalance(),
                account.createdAt(),
                account.updatedAt(),
                account.providerCode(),
                account.archivedAt());
    }

    private AccountResponse toResponse(WalletAccount walletAccount) {
        String icon =
                walletAccount.icon() != null && !walletAccount.icon().isBlank()
                        ? walletAccount.icon()
                        : "wallet";
        String color =
                walletAccount.color() != null && !walletAccount.color().isBlank()
                        ? walletAccount.color()
                        : "#0ea5e9";
        return new AccountResponse(
                walletAccount.id(),
                walletAccount.userId(),
                walletAccount.name(),
                AccountTypeMapper.toDto(walletAccount.type()),
                CurrencyMapper.toDto(walletAccount.currency()),
                icon,
                color,
                walletAccount.startingBalance(),
                walletAccount.startingBalanceAt(),
                walletAccount.currentBalance(),
                walletAccount.createdAt(),
                walletAccount.updatedAt(),
                walletAccount.provider() != null ? walletAccount.provider().code() : null,
                walletAccount.archivedAt());
    }
}
