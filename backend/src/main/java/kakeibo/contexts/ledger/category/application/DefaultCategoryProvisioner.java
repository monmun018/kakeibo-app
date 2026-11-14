package kakeibo.contexts.ledger.category.application;

import java.util.UUID;

/**
 * Cross-context application contract owned by Ledger to provision default categories for a user.
 */
public interface DefaultCategoryProvisioner {

    /** Creates the default categories for a newly registered user in the requested locale. */
    void provisionDefaults(UUID userId, String localeTag);
}
