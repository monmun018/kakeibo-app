package kakeibo.api.mapper;

import kakeibo.api.contract.common.CurrencyDto;
import kakeibo.sharedkernel.domain.Currency;

/** Converts between API-owned currency DTOs and domain Currency primitives. */
public final class CurrencyMapper {

    private CurrencyMapper() {}

    /** Converts an API currency DTO to the domain {@link Currency}, preserving {@code null}. */
    public static Currency toDomain(CurrencyDto dto) {
        if (dto == null) {
            return null;
        }
        return switch (dto) {
            case JPY -> Currency.JPY;
            case USD -> Currency.USD;
            case VND -> Currency.VND;
        };
    }

    /** Converts a domain {@link Currency} to the API currency DTO, preserving {@code null}. */
    public static CurrencyDto toDto(Currency domain) {
        if (domain == null) {
            return null;
        }
        return switch (domain) {
            case JPY -> CurrencyDto.JPY;
            case USD -> CurrencyDto.USD;
            case VND -> CurrencyDto.VND;
        };
    }
}
