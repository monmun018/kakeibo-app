package kakeibo.contexts.reporting.infrastructure.external;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService.ListCategoriesQuery;
import kakeibo.contexts.reporting.application.port.ReportingCategoryPort;
import org.springframework.stereotype.Component;

@Component
public class LedgerReportingCategoryAdapter implements ReportingCategoryPort {

  private final CategoryApplicationService categories;

  public LedgerReportingCategoryAdapter(CategoryApplicationService categories) {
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
