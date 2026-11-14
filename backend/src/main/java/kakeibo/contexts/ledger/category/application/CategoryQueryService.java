package kakeibo.contexts.ledger.category.application;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.sharedkernel.domain.CategoryType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Provides read-only category projections for Ledger consumers. */
@Service
public class CategoryQueryService {
    private static final String DEFAULT_ICON = "dots";
    private static final String DEFAULT_COLOR = "#9ca3af";

    private final CategoryRepository categories;

    /** Creates the category query boundary. */
    public CategoryQueryService(CategoryRepository categories) {
        this.categories = categories;
    }

    /** Returns the queried user's categories in repository-defined display order. */
    @Transactional(readOnly = true)
    public List<CategoryResult> listByUser(ListCategoriesQuery query) {
        return categories.findByUserId(query.userId()).stream()
                .map(CategoryQueryService::toResult)
                .toList();
    }

    /** Applies stable display defaults while mapping an aggregate to the shared response shape. */
    static CategoryResult toResult(Category category) {
        return new CategoryResult(
                category.id(),
                category.userId(),
                category.name(),
                category.type(),
                category.parentId(),
                category.sortOrder(),
                category.icon() != null ? category.icon() : DEFAULT_ICON,
                category.color() != null ? category.color() : DEFAULT_COLOR);
    }

    /** Identifies the user whose categories are requested. */
    public record ListCategoriesQuery(UUID userId) {}

    /** Carries the stable category response shape exposed to API and reporting callers. */
    public record CategoryResult(
            UUID id,
            UUID userId,
            String name,
            CategoryType type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color) {}
}
