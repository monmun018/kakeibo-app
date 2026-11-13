package kakeibo.api.mapper;

import kakeibo.api.contract.categories.CategoryTypeDto;
import kakeibo.sharedkernel.domain.CategoryType;

/** Converts between API-owned category type DTOs and domain CategoryType primitives. */
public final class CategoryTypeMapper {

    private CategoryTypeMapper() {}

    /** Converts an API category type DTO to the domain {@link CategoryType}, preserving {@code null}. */
    public static CategoryType toDomain(CategoryTypeDto dto) {
        if (dto == null) {
            return null;
        }
        return switch (dto) {
            case INCOME -> CategoryType.INCOME;
            case EXPENSE -> CategoryType.EXPENSE;
        };
    }

    /** Converts a domain {@link CategoryType} to the API category type DTO, preserving {@code null}. */
    public static CategoryTypeDto toDto(CategoryType domain) {
        if (domain == null) {
            return null;
        }
        return switch (domain) {
            case INCOME -> CategoryTypeDto.INCOME;
            case EXPENSE -> CategoryTypeDto.EXPENSE;
        };
    }
}
