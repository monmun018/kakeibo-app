package kakeibo.contexts.reporting.infrastructure.integration;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.contexts.reporting.application.ReportingCategoryQuery;
import org.springframework.stereotype.Component;

/** Integration adapter mapping Ledger category queries to Reporting category projections. */
@Component
public class LedgerReportingCategoryQuery implements ReportingCategoryQuery {

    private final CategoryQueryService categories;

    public LedgerReportingCategoryQuery(CategoryQueryService categories) {
        this.categories = categories;
    }

    @Override
    public List<CategoryView> listByUser(UUID userId) {
        return categories.listByUser(new ListCategoriesQuery(userId)).stream()
                .map(
                        category ->
                                new CategoryView(
                                        category.id(), category.name(), category.type().value(), category.color()))
                .toList();
    }
}
