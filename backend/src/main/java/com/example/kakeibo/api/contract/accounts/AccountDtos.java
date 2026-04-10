package com.example.kakeibo.api.contract.accounts;

import com.example.kakeibo.contexts.accounts.domain.AccountType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public class AccountDtos {

    public record CreateAccountRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull AccountType type,
            @NotNull Currency currency,
            @Size(max = 64) String icon,
            @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String color,
            BigDecimal startingBalance) {}

    public record UpdateAccountRequest(
            @Size(max = 100) String name,
            AccountType type,
            Currency currency,
            @Size(max = 64) String icon,
            @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String color,
            BigDecimal startingBalance) {}

    public record AdjustBalanceRequest(
            @NotNull BigDecimal targetBalance,
            @Size(max = 500) String note) {}

    public record AccountResponse(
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
            OffsetDateTime updatedAt) {}
}
