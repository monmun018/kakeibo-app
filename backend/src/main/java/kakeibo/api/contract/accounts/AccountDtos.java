package kakeibo.api.contract.accounts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.api.contract.common.CurrencyDto;

public class AccountDtos {

  public record CreateAccountRequest(
      @NotBlank @Size(max = 100) String name,
      @NotNull AccountTypeDto type,
      @NotNull CurrencyDto currency,
      @Size(max = 64) String icon,
      @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String color,
      BigDecimal startingBalance,
      Short providerCode) {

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

  public record UpdateAccountRequest(
      @Size(max = 100) String name,
      AccountTypeDto type,
      CurrencyDto currency,
      @Size(max = 64) String icon,
      @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String color,
      BigDecimal startingBalance,
      Short providerCode) {

    public UpdateAccountRequest(
        String name,
        AccountTypeDto type,
        CurrencyDto currency,
        String icon,
        String color,
        BigDecimal startingBalance) {
      this(name, type, currency, icon, color, startingBalance, null);
    }
  }

  public record AdjustBalanceRequest(
      @NotNull BigDecimal targetBalance, @Size(max = 500) String note) {}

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
      Short providerCode) {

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
          null);
    }
  }
}
