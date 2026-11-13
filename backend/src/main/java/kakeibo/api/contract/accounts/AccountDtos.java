package kakeibo.api.contract.accounts;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.common.CurrencyDto;

/** Request and response DTO contracts for account management endpoints. */
public class AccountDtos {

    /** Request payload for creating a ledger account with optional starting balance and provider code. */
    public record CreateAccountRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull AccountTypeDto type,
            @NotNull CurrencyDto currency,
            @Size(max = 64) String icon,
            @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String color,
            BigDecimal startingBalance,
            Short providerCode) {

        /** Compatibility constructor defaulting {@code providerCode} to {@code null}. */
        public CreateAccountRequest(
                String name,
                AccountTypeDto type,
                CurrencyDto currency,
                String icon,
                String color,
                BigDecimal startingBalance) {
            this(name, type, currency, icon, color, startingBalance, null);
        }
    }

    /** Represents a partial account update while retaining JSON field-presence semantics. */
    public static final class UpdateAccountRequest {
        @Size(max = 100)
        private String name;

        private AccountTypeDto type;
        private CurrencyDto currency;

        @Size(max = 64)
        private String icon;

        @Pattern(regexp = "^#[0-9a-fA-F]{6}$")
        private String color;

        private BigDecimal startingBalance;
        private Short providerCode;
        private boolean providerCodeSpecified;

        public UpdateAccountRequest() {}

        public String name() {
            return name;
        }

        public AccountTypeDto type() {
            return type;
        }

        public CurrencyDto currency() {
            return currency;
        }

        public String icon() {
            return icon;
        }

        public String color() {
            return color;
        }

        public BigDecimal startingBalance() {
            return startingBalance;
        }

        public Short providerCode() {
            return providerCode;
        }

        public boolean providerCodeSpecified() {
            return providerCodeSpecified;
        }

        public void setName(String name) {
            this.name = name;
        }

        public void setType(AccountTypeDto type) {
            this.type = type;
        }

        public void setCurrency(CurrencyDto currency) {
            this.currency = currency;
        }

        public void setIcon(String icon) {
            this.icon = icon;
        }

        public void setColor(String color) {
            this.color = color;
        }

        public void setStartingBalance(BigDecimal startingBalance) {
            this.startingBalance = startingBalance;
        }

        @JsonSetter(value = "providerCode", nulls = Nulls.SET)
        public void setProviderCode(Short providerCode) {
            this.providerCode = providerCode;
            this.providerCodeSpecified = true;
        }
    }

    /** Request payload for adjusting an account balance to {@code targetBalance} with an optional note. */
    public record AdjustBalanceRequest(
            @NotNull BigDecimal targetBalance, @Size(max = 500) String note) {}

    /** Account representation returned by account endpoints, including optional provider and archival metadata. */
    public record AccountResponse(
            UUID id,
            UUID userId,
            String name,
            AccountTypeDto type,
            CurrencyDto currency,
            String icon,
            String color,
            BigDecimal startingBalance,
            LocalDate startingBalanceAt,
            BigDecimal currentBalance,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            Short providerCode,
            OffsetDateTime archivedAt) {

        /** Compatibility constructor defaulting {@code archivedAt} to {@code null}. */
        public AccountResponse(
                UUID id,
                UUID userId,
                String name,
                AccountTypeDto type,
                CurrencyDto currency,
                String icon,
                String color,
                BigDecimal startingBalance,
                LocalDate startingBalanceAt,
                BigDecimal currentBalance,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt,
                Short providerCode) {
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
                    providerCode,
                    null);
        }

        /** Legacy compatibility constructor defaulting {@code providerCode} and {@code archivedAt} to {@code null}. */
        public AccountResponse(
                UUID id,
                UUID userId,
                String name,
                AccountTypeDto type,
                CurrencyDto currency,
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
    }

    /** Response containing safe deletion preview, counterpart wallet impacts, and revision token. */
    public record AccountDeletionPreviewResponse(
            UUID accountId,
            String accountName,
            CurrencyDto currency,
            BigDecimal currentBalance,
            long activeTransactionsCount,
            long softDeletedTransactionsCount,
            long directTransactionsCount,
            long transfersCount,
            long bankImportRulesCount,
            long csvImportSessionsCount,
            List<AffectedWalletResponse> affectedWallets,
            String previewRevision,
            List<String> eligiblePolicies,
            List<String> blockers) {}

    /** Response detail of an affected counterpart wallet with simulated policy balances. */
    public record AffectedWalletResponse(
            UUID counterpartAccountId,
            String counterpartAccountName,
            CurrencyDto currency,
            BigDecimal currentBalance,
            int outgoingTransfersCount,
            int incomingTransfersCount,
            BigDecimal preserveCounterpartSimulatedBalance,
            BigDecimal deleteRelatedSimulatedBalance,
            boolean isArchived) {}

    /** Request payload for safe account deletion with policy and concurrency tokens. */
    public record DeleteAccountRequest(
            String transferPolicy,
            String previewRevision,
            String confirmationAccountName,
            String idempotencyKey,
            UUID backupJobId,
            Boolean backupAcknowledged,
            Boolean backupSkipped,
            UUID operationId) {}

    /** Response receipt representing the completed safe account deletion operation. */
    public record AccountDeletionOperationResponse(
            UUID operationId,
            UUID accountId,
            String transferPolicy,
            long convertedTransfersCount,
            long deletedTransfersCount,
            long purgedTransactionsCount,
            List<UUID> affectedCounterpartAccountIds,
            OffsetDateTime completedAt) {}
}
