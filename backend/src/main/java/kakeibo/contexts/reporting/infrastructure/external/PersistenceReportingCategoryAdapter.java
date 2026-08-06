package kakeibo.contexts.reporting.infrastructure.external;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import kakeibo.contexts.reporting.application.port.ReportingCategoryPort;
import org.springframework.stereotype.Component;

@Component
public class PersistenceReportingCategoryAdapter implements ReportingCategoryPort {

  private final CategoryRepository categoryRepository;

  public PersistenceReportingCategoryAdapter(CategoryRepository categoryRepository) {
    this.categoryRepository = categoryRepository;
  }

  @Override
  public List<CategoryView> listByUser(UUID userId) {
    return categoryRepository.findByUserIdOrderBySortOrderAscNameAsc(userId).stream()
        .map(
            category ->
                new CategoryView(
                    category.getId(), category.getName(), category.getType(), category.getColor()))
        .toList();
  }
}
