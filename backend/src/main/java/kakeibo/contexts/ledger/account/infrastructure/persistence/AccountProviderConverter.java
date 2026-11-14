package kakeibo.contexts.ledger.account.infrastructure.persistence;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import kakeibo.contexts.ledger.account.domain.AccountProvider;

/** Converts an AccountProvider domain enum to and from its persistent SMALLINT code. */
@Converter(autoApply = true)
public class AccountProviderConverter implements AttributeConverter<AccountProvider, Short> {

    @Override
    public Short convertToDatabaseColumn(AccountProvider attribute) {
        return attribute != null ? attribute.code() : null;
    }

    @Override
    public AccountProvider convertToEntityAttribute(Short dbData) {
        return dbData != null ? AccountProvider.fromCode(dbData) : null;
    }
}
