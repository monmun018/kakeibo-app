package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.imports.MufgImportDtos.MufgCommitItemDto;
import kakeibo.api.contract.imports.MufgImportDtos.MufgCommitRequest;
import kakeibo.api.contract.imports.MufgImportDtos.MufgCommitResponse;
import kakeibo.api.contract.imports.MufgImportDtos.MufgPreviewResponse;
import kakeibo.api.contract.imports.MufgImportDtos.MufgSetupResponse;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.application.MufgCommitResult;
import kakeibo.contexts.imports.mufg.application.MufgImportService;
import kakeibo.contexts.imports.mufg.application.MufgPreviewResult;
import kakeibo.contexts.imports.mufg.application.MufgSetupQueryService;
import kakeibo.contexts.imports.mufg.application.MufgSetupQueryService.MufgSetupInfo;
import kakeibo.contexts.imports.mufg.domain.MufgCsvPreviewItem;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.platform.security.UserPrincipal;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

class MufgImportControllerTest {

    private final MufgSetupQueryService setupQueries = mock(MufgSetupQueryService.class);
    private final MufgImportService importService = mock(MufgImportService.class);
    private final MufgImportController controller =
            new MufgImportController(setupQueries, importService);

    private final UUID userId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UserPrincipal principal =
            new UserPrincipal(userId, "user@example.com", "ROLE_USER");

    @Test
    void getSetupReturnsEligibleAccountsAndRules() {
        AccountResult acc =
                new AccountResult(
                        accountId,
                        userId,
                        "MUFG Account",
                        AccountType.BANK,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.MUFG);

        when(setupQueries.getSetupInfo(userId))
                .thenReturn(new MufgSetupInfo(List.of(acc), List.of(), List.of(), true));

        ResponseEntity<MufgSetupResponse> response = controller.getSetup(principal);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().ready()).isTrue();
        assertThat(response.getBody().eligibleAccounts()).hasSize(1);
        assertThat(response.getBody().eligibleAccounts().get(0).providerCode()).isEqualTo((short) 101);
    }

    @Test
    void previewEndpointParsesAndReturnsPreviewResponse() {
        MockMultipartFile file =
                new MockMultipartFile("file", "mufg.csv", "text/csv", "test csv bytes".getBytes());

        MufgPreviewResult mockResult =
                new MufgPreviewResult(
                        "prev-1", "token-123", accountId, BankSourceMode.STRICT, 1, 1, 0, List.of(), List.of());

        when(importService.preview(eq(userId), eq(accountId), eq(BankSourceMode.STRICT), any()))
                .thenReturn(mockResult);

        ResponseEntity<MufgPreviewResponse> response =
                controller.preview(principal, accountId, "STRICT", file);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().previewId()).isEqualTo("prev-1");
        assertThat(response.getBody().previewToken()).isEqualTo("token-123");
        assertThat(response.getBody().totalRows()).isEqualTo(1);
    }

    @Test
    void commitEndpointDelegatesToService() {
        UUID catId = UUID.randomUUID();
        MufgCommitItemDto item =
                new MufgCommitItemDto(
                        "row-1",
                        "hash-123",
                        "expense",
                        catId,
                        null,
                        "note",
                        new MufgCsvPreviewItem.BankFields(
                                LocalDate.of(2026, 7, 2),
                                "デビット1",
                                "スイカ",
                                "スイカ",
                                new BigDecimal("1000"),
                                "振替支払い",
                                new BigDecimal("99418")));

        MufgCommitRequest request =
                new MufgCommitRequest("token-123", accountId, "STRICT", List.of(item));

        UUID txId = UUID.randomUUID();
        when(importService.commit(
                        eq(userId),
                        eq(accountId),
                        eq(BankSourceMode.STRICT),
                        eq("token-123"),
                        any(),
                        eq("SKIP")))
                .thenReturn(new MufgCommitResult(1, 0, List.of(txId)));

        ResponseEntity<MufgCommitResponse> response = controller.commit(principal, request);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().committedCount()).isEqualTo(1);
        assertThat(response.getBody().sourceRecoveryPending()).isFalse();
        assertThat(response.getBody().transactionIds()).containsExactly(txId);
    }
}
