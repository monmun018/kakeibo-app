package kakeibo.contexts.ledger.category.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CategoryQueryServiceTest {
    @Mock private CategoryRepository categories;
    @InjectMocks private CategoryQueryService queries;

    @Test
    void exposesListByUserQueryEntryPoint() throws NoSuchMethodException {
        var method = CategoryQueryService.class.getDeclaredMethod("listByUser", ListCategoriesQuery.class);
        assertThat(method).isNotNull();
    }

    @Test
    void listByUserPreservesCategoryResponseShape() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        when(categories.findByUserId(userId))
                .thenReturn(
                        List.of(
                                new Category(
                                        id, userId, "Food", CategoryType.EXPENSE, null, 1, null, null, now, now)));

        assertThat(queries.listByUser(new ListCategoriesQuery(userId)))
                .singleElement()
                .satisfies(
                        result -> {
                            assertThat(result.id()).isEqualTo(id);
                            assertThat(result.icon()).isEqualTo("dots");
                            assertThat(result.color()).isEqualTo("#9ca3af");
                        });
    }
}
