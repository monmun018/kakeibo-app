package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.api.contract.transactions.TransactionDtos.TransactionReadResponse;
import kakeibo.api.contract.transactions.TransactionTypeDto;
import kakeibo.contexts.imports.application.mufg.MufgImportService;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionReadItem;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.platform.security.UserPrincipal;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** Unit tests verifying single transaction retrieval endpoint on {@link TransactionController}. */
class TransactionControllerTest {

    private TransactionCommands transactionCommands;
    private TransactionQueryService transactionQueries;
    private TransactionSourceRepository sources;
    private MufgImportService mufgImportService;
    private TransactionController controller;

    private final UUID userId = UUID.randomUUID();
    private final UUID transactionId = UUID.randomUUID();
    private final UserPrincipal principal = new UserPrincipal(userId, "user@example.com", "USER");

    @BeforeEach
    void setUp() {
        transactionCommands = mock(TransactionCommands.class);
        transactionQueries = mock(TransactionQueryService.class);
        sources = mock(TransactionSourceRepository.class);
        mufgImportService = mock(MufgImportService.class);
        controller =
                new TransactionController(
                        transactionCommands, transactionQueries, sources, mufgImportService);
    }

    @Test
    void getReturnsTransactionWhenFound() {
        // Step 1: Arrange read projection item
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        TransactionReadItem item =
                new TransactionReadItem(
                        transactionId,
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(1500),
                        Currency.JPY,
                        LocalDate.of(2026, 9, 12),
                        accountId,
                        null,
                        categoryId,
                        "Lunch set",
                        "Lunch set note",
                        "POSTED",
                        null);
        when(transactionQueries.get(userId, transactionId)).thenReturn(item);

        // Step 2: Invoke controller get endpoint
        ResponseEntity<TransactionReadResponse> response = controller.get(principal, transactionId);

        // Step 3: Assert response details
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().transactionId()).isEqualTo(transactionId);
        assertThat(response.getBody().amount()).isEqualByComparingTo("1500");
        assertThat(response.getBody().type()).isEqualTo(TransactionTypeDto.EXPENSE);
        assertThat(response.getBody().note()).isEqualTo("Lunch set note");
        assertThat(response.getBody().counterpartyName()).isEqualTo("Lunch set");
    }

    @Test
    void getPropagatesNotFoundExceptionWhenTransactionNotFound() {
        // Step 1: Arrange query service throwing NotFoundException
        when(transactionQueries.get(userId, transactionId))
                .thenThrow(new NotFoundException("Transaction not found"));

        // Step 2 & 3: Invoke controller and verify exception propagation
        assertThatThrownBy(() -> controller.get(principal, transactionId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Transaction not found");
    }
}
