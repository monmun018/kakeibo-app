package kakeibo.api.mapper;

import kakeibo.api.contract.accounts.AccountTypeDto;
import kakeibo.contexts.ledger.account.domain.AccountType;

/** Converts between API-owned account type DTOs and domain AccountType primitives. */
public final class AccountTypeMapper {

    private AccountTypeMapper() {}

    /** Converts an API account type DTO to the domain {@link AccountType}, preserving {@code null}. */
    public static AccountType toDomain(AccountTypeDto dto) {
        if (dto == null) {
            return null;
        }
        return switch (dto) {
            case CASH -> AccountType.CASH;
            case BANK -> AccountType.BANK;
            case CARD -> AccountType.CARD;
            case EWALLET -> AccountType.EWALLET;
        };
    }

    /** Converts a domain {@link AccountType} to the API account type DTO, preserving {@code null}. */
    public static AccountTypeDto toDto(AccountType domain) {
        if (domain == null) {
            return null;
        }
        return switch (domain) {
            case CASH -> AccountTypeDto.CASH;
            case BANK -> AccountTypeDto.BANK;
            case CARD -> AccountTypeDto.CARD;
            case EWALLET -> AccountTypeDto.EWALLET;
        };
    }
}
