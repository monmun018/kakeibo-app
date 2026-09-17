package kakeibo.contexts.ledger.category.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionCategoryUsage;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates category creation, updates, and guarded deletion. */
@Service
public class CategoryCommandService {
  private static final String DEFAULT_ICON = "dots";
  private static final String DEFAULT_COLOR = "#9ca3af";

  private final CategoryRepository categories;
  private final TransactionCategoryUsage transactionUsage;
  private final Clock clock;

  /** Creates the category mutation boundary with an application clock. */
  public CategoryCommandService(
      CategoryRepository categories, TransactionCategoryUsage transactionUsage, Clock clock) {
    this.categories = categories;
    this.transactionUsage = transactionUsage;
    this.clock = clock;
  }

  /** Creates a category after validating ownership of an optional parent. */
  @Transactional
  public CategoryResult create(CreateCategoryCommand command) {
    validateParent(command.userId(), command.parentId());
    OffsetDateTime now = OffsetDateTime.now(clock);
    Category saved =
        categories.save(
            new Category(
                null,
                command.userId(),
                command.name(),
                command.type(),
                command.parentId(),
                command.sortOrder(),
                command.icon() != null ? command.icon() : DEFAULT_ICON,
                command.color() != null ? command.color() : DEFAULT_COLOR,
                now,
                now));
    return CategoryQueryService.toResult(saved);
  }

  /** Updates mutable category details while preserving identity and creation time. */
  @Transactional
  public CategoryResult update(UpdateCategoryCommand command) {
    Category current =
        categories
            .findOwned(command.userId(), command.categoryId())
            .orElseThrow(() -> new NotFoundException("Category not found"));
    UUID parentId = current.parentId();
    if (command.parentId() != null) {
      validateParent(command.userId(), command.parentId());
      parentId = command.parentId();
    }
    Category updated =
        current.changeDetails(
            command.name() != null ? command.name() : current.name(),
            command.type() != null ? command.type() : current.type(),
            parentId,
            command.sortOrder() != null ? command.sortOrder() : current.sortOrder(),
            command.icon() != null ? command.icon() : current.icon(),
            command.color() != null ? command.color() : current.color(),
            OffsetDateTime.now(clock));
    return CategoryQueryService.toResult(categories.save(updated));
  }

  /** Deletes an owned category only when no active transaction still uses it. */
  @Transactional
  public void delete(DeleteCategoryCommand command) {
    // Step 1: Verify category exists and is owned by the user
    categories
        .findOwned(command.userId(), command.categoryId())
        .orElseThrow(() -> new NotFoundException("Category not found"));

    // Step 2: Purge soft-deleted transactions if needed
    transactionUsage.purgeSoftDeletedForCategory(command.userId(), command.categoryId());

    // Step 3: Reject deletion if active transactions still reference this category
    if (transactionUsage.hasActiveTransactionsForCategory(command.userId(), command.categoryId())) {
      throw new CategoryHasTransactionsException();
    }

    // Step 4: Delete the category and let database cascade cleanup dependent entities
    categories.deleteOwned(command.userId(), command.categoryId());
  }

  /** Rejects a parent reference unless it identifies a category owned by the same user. */
  private void validateParent(UUID userId, UUID parentId) {
    if (parentId != null && categories.findOwned(userId, parentId).isEmpty()) {
      throw new NotFoundException("Parent category not found");
    }
  }

  /** Describes creation of a category and optional hierarchy metadata. */
  public record CreateCategoryCommand(
      UUID userId,
      String name,
      CategoryType type,
      UUID parentId,
      Integer sortOrder,
      String icon,
      String color) {}

  /** Describes mutable category details. */
  public record UpdateCategoryCommand(
      UUID userId,
      UUID categoryId,
      String name,
      CategoryType type,
      UUID parentId,
      Integer sortOrder,
      String icon,
      String color) {}

  /** Identifies an owned category to delete. */
  public record DeleteCategoryCommand(UUID userId, UUID categoryId) {}
}
