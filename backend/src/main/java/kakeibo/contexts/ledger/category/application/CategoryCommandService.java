package kakeibo.contexts.ledger.category.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionCategoryUsage;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates category creation, updates, and guarded deletion. */
@Service
public class CategoryCommandService {
    private static final String DEFAULT_ICON = "dots";
    private static final String DEFAULT_COLOR = "#9ca3af";

    private final CategoryRepository categories;
    private final TransactionCategoryUsage transactionUsage;
    private final ApplicationEventPublisher applicationEvents;
    private final Clock clock;

    /** Creates the category mutation boundary with an application clock. */
    public CategoryCommandService(
            CategoryRepository categories, TransactionCategoryUsage transactionUsage, Clock clock) {
        this(categories, transactionUsage, event -> {}, clock);
    }

    /**
     * Creates the category mutation boundary with persistence, usage checks, event publishing, and an
     * application clock.
     */
    @Autowired
    public CategoryCommandService(
            CategoryRepository categories,
            TransactionCategoryUsage transactionUsage,
            ApplicationEventPublisher applicationEvents,
            Clock clock) {
        this.categories = categories;
        this.transactionUsage = transactionUsage;
        this.applicationEvents = applicationEvents != null ? applicationEvents : event -> {};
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

    /**
     * Updates mutable category details while preserving identity and creation time, and triggers
     * monthly reporting snapshot rebuilds when reporting-relevant metadata (name or type) changes.
     */
    @Transactional
    public CategoryResult update(UpdateCategoryCommand command) {
        // Step 1: Load owned category and validate optional parent hierarchy
        Category current =
                categories
                        .findOwned(command.userId(), command.categoryId())
                        .orElseThrow(() -> new NotFoundException("Category not found"));
        UUID parentId = current.parentId();
        if (command.parentId() != null) {
            validateParent(command.userId(), command.parentId());
            parentId = command.parentId();
        }

        // Step 2: Apply detail updates and persist the category aggregate
        Category updated =
                current.changeDetails(
                        command.name() != null ? command.name() : current.name(),
                        command.type() != null ? command.type() : current.type(),
                        parentId,
                        command.sortOrder() != null ? command.sortOrder() : current.sortOrder(),
                        command.icon() != null ? command.icon() : current.icon(),
                        command.color() != null ? command.color() : current.color(),
                        OffsetDateTime.now(clock));
        Category saved = categories.save(updated);

        // Step 3: Trigger reporting snapshot rebuilds only when name or type changed
        boolean reportingMetadataChanged =
                !Objects.equals(current.name(), saved.name()) || current.type() != saved.type();
        if (reportingMetadataChanged) {
            Set<YearMonth> affectedMonths =
                    transactionUsage.findActiveTransactionMonthsForCategory(command.userId(), saved.id());
            if (affectedMonths != null && !affectedMonths.isEmpty()) {
                applicationEvents.publishEvent(
                        new CategoryReportRebuildEvent(
                                command.userId(), saved.id(), Set.copyOf(affectedMonths)));
            }
        }

        return CategoryQueryService.toResult(saved);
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
