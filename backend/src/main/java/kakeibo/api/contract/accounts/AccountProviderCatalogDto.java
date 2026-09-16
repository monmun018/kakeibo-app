package kakeibo.api.contract.accounts;

import java.util.List;

/** Carries account provider metadata for catalog listing. */
public record AccountProviderCatalogDto(
    short code,
    String key,
    String label,
    List<String> allowedTypes,
    List<String> allowedCurrencies) {}
