package kakeibo.contexts.ledger.category.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persists category aggregates with user-ownership filters. */
public interface CategoryRepository {
    /** Finds a category only when it belongs to the supplied user. */
    Optional<Category> findOwned(UUID userId, UUID categoryId);

    /** Returns all categories owned by a user in display order. */
    List<Category> findByUserId(UUID userId);

    /** Creates or updates a category aggregate. */
    Category save(Category category);

    /** Deletes a category only when it belongs to the supplied user. */
    void deleteOwned(UUID userId, UUID categoryId);
}
