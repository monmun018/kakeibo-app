package kakeibo.contexts.ledger.category.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.UserRegisteredEvent;
import kakeibo.contexts.ledger.category.application.CategoryCommandService.CreateCategoryCommand;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.sharedkernel.domain.CategoryType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DefaultCategoryProvisioningServiceTest {

    private static final int EXPECTED_JA_JP_CATEGORY_COUNT = 17;
    private static final int EXPECTED_VIETNAMESE_CATEGORY_COUNT = 15;
    private static final int EXPECTED_ENGLISH_CATEGORY_COUNT = 16;

    private final CategoryCommandService categoryCommands = mock(CategoryCommandService.class);
    private final CategoryQueryService categoryQueries = mock(CategoryQueryService.class);

    private DefaultCategoryProvisioningService service;

    @BeforeEach
    void setUp() {
        service = new DefaultCategoryProvisioningService(categoryCommands, categoryQueries);
    }

    @Test
    void provisionDefaultsProvisionsCategoriesWhenUserHasNone() {
        UUID userId = UUID.randomUUID();
        when(categoryQueries.listByUser(new ListCategoriesQuery(userId))).thenReturn(List.of());

        service.provisionDefaults(userId, "JA-JP");

        ArgumentCaptor<CreateCategoryCommand> captor =
                ArgumentCaptor.forClass(CreateCategoryCommand.class);
        verify(categoryCommands, times(EXPECTED_JA_JP_CATEGORY_COUNT)).create(captor.capture());

        List<CreateCategoryCommand> created = captor.getAllValues();
        assertThat(created).extracting(CreateCategoryCommand::userId).containsOnly(userId);
        assertThat(created).extracting(CreateCategoryCommand::name).contains("食費", "給与");
    }

    @Test
    void provisionDefaultsIsNoOpWhenUserAlreadyHasCategories() {
        UUID userId = UUID.randomUUID();
        CategoryResult existingCategory =
                new CategoryResult(
                        UUID.randomUUID(), userId, "Custom", CategoryType.EXPENSE, null, 1, "icon", "#000000");
        when(categoryQueries.listByUser(new ListCategoriesQuery(userId)))
                .thenReturn(List.of(existingCategory));

        service.provisionDefaults(userId, "en");

        verify(categoryCommands, never()).create(any());
    }

    @Test
    void provisionDefaultsFallsBackToEnglishForUnknownLocale() {
        UUID userId = UUID.randomUUID();
        when(categoryQueries.listByUser(new ListCategoriesQuery(userId))).thenReturn(List.of());

        service.provisionDefaults(userId, "unknown-locale");

        ArgumentCaptor<CreateCategoryCommand> captor =
                ArgumentCaptor.forClass(CreateCategoryCommand.class);
        verify(categoryCommands, times(EXPECTED_ENGLISH_CATEGORY_COUNT)).create(captor.capture());

        List<CreateCategoryCommand> created = captor.getAllValues();
        assertThat(created).extracting(CreateCategoryCommand::name).contains("Food & Dining", "Salary");
    }

    @Test
    void onUserRegisteredProvisionsDefaultsForEventUserAndLocale() {
        UUID userId = UUID.randomUUID();
        when(categoryQueries.listByUser(new ListCategoriesQuery(userId))).thenReturn(List.of());

        service.onUserRegistered(new UserRegisteredEvent(userId, "vi-VN"));

        ArgumentCaptor<CreateCategoryCommand> captor =
                ArgumentCaptor.forClass(CreateCategoryCommand.class);
        verify(categoryCommands, times(EXPECTED_VIETNAMESE_CATEGORY_COUNT)).create(captor.capture());
        assertThat(captor.getAllValues()).extracting(CreateCategoryCommand::userId).containsOnly(userId);
        assertThat(captor.getAllValues()).extracting(CreateCategoryCommand::name).contains("Ăn uống", "Lương");
    }
}
