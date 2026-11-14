package kakeibo.contexts.imports.mufg.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.contexts.imports.application.port.BankSourceRegistry.BatchReservationResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistry.DuplicateCheckResult;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.application.MufgImportService.MufgCommitItemRequest;
import kakeibo.contexts.imports.mufg.domain.MufgCsvParseResult;
import kakeibo.contexts.imports.mufg.domain.MufgCsvPreviewItem;
import kakeibo.contexts.imports.mufg.domain.MufgCsvRow;
import kakeibo.contexts.imports.mufg.domain.MufgSourceNormalizer;
import kakeibo.contexts.imports.mufg.infrastructure.csv.MufgCsvParser;
import kakeibo.contexts.imports.rules.application.BankImportRuleService;
import kakeibo.contexts.imports.rules.application.BankImportRuleService.RuleMatchResult;
import kakeibo.contexts.imports.rules.domain.BankImportRule;
import kakeibo.contexts.imports.rules.domain.RuleAction;
import kakeibo.contexts.imports.rules.domain.RuleActionKind;
import kakeibo.contexts.imports.rules.domain.RuleApplicationMode;
import kakeibo.contexts.imports.rules.domain.RuleCondition;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordTransferCommand;
import kakeibo.contexts.ledger.transaction.application.ResetImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandResult;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class MufgImportServiceTest {

    private final MufgCsvParser parser = mock(MufgCsvParser.class);
    private final MufgSourceNormalizer canonicalizer = new MufgSourceNormalizer();
    private final BankSourceRegistry sourceRegistry = mock(BankSourceRegistry.class);
    private final BankImportRuleService ruleService = mock(BankImportRuleService.class);
    private final AccountQueryService accountQueries = mock(AccountQueryService.class);
    private final CategoryQueryService categoryQueries = mock(CategoryQueryService.class);
    private final TransactionCommands transactionCommands = mock(TransactionCommands.class);
    private final TransactionQueryService transactionQueries = mock(TransactionQueryService.class);

    private final PlatformTransactionManager transactionManager =
            new AbstractPlatformTransactionManager() {
                @Override
                protected Object doGetTransaction() {
                    return new Object();
                }

                @Override
                protected void doBegin(Object transaction, TransactionDefinition definition) {}

                @Override
                protected void doCommit(DefaultTransactionStatus status) {}

                @Override
                protected void doRollback(DefaultTransactionStatus status) {}
            };

    private MufgImportService service;

    private final UUID userId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final AccountResult mufgAccount =
            new AccountResult(
                    accountId,
                    userId,
                    "MUFG Main",
                    AccountType.BANK,
                    Currency.JPY,
                    null,
                    null,
                    BigDecimal.ZERO,
                    LocalDate.now(),
                    BigDecimal.ZERO,
                    OffsetDateTime.now(),
                    OffsetDateTime.now(),
                    AccountProvider.MUFG);

    @BeforeEach
    void setUp() {
        service =
                new MufgImportService(
                        parser,
                        canonicalizer,
                        sourceRegistry,
                        ruleService,
                        accountQueries,
                        categoryQueries,
                        transactionCommands,
                        transactionQueries,
                        transactionManager,
                        new MufgPreviewTokenCodec(
                                "test-token-secret-with-sufficient-length-32-bytes"));
        when(ruleService.loadApplicableRules(any(), anyShort(), any())).thenReturn(List.of());
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));
        when(categoryQueries.listByUser(any(ListCategoriesQuery.class))).thenReturn(List.of());
        when(accountQueries.listByUser(any())).thenReturn(List.of());
        when(sourceRegistry.renewBatch(any(), any())).thenReturn(true);
    }

    @Test
    void previewParsesCsvMatchesRulesAndChecksDuplicates() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row1 =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row1), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));

        UUID targetAccId = UUID.randomUUID();
        when(accountQueries.listByUser(any(AccountQueryService.ListAccountsQuery.class)))
                .thenReturn(
                        List.of(
                                new AccountQueryService.AccountResult(
                                        targetAccId,
                                        userId,
                                        "Suica",
                                        AccountType.EWALLET,
                                        Currency.JPY,
                                        "wallet",
                                        "#0ea5e9",
                                        BigDecimal.ZERO,
                                        LocalDate.now(),
                                        BigDecimal.ZERO,
                                        OffsetDateTime.now(),
                                        OffsetDateTime.now(),
                                        AccountProvider.SUICA)));
        BankImportRule rule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        (short) 101,
                        null,
                        "Suica Transfer",
                        true,
                        10,
                        new RuleCondition.Leaf("details", "contains", "スイカ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET,
                                null,
                                targetAccId,
                                (short) 201,
                                RuleApplicationMode.AUTO),
                        null,
                        null);
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(rule), null, rule));

        MufgPreviewResult result =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        assertThat(result.totalRows()).isEqualTo(1);
        assertThat(result.newRowsCount()).isEqualTo(1);
        assertThat(result.duplicateRowsCount()).isEqualTo(0);
        assertThat(result.items()).hasSize(1);

        MufgCsvPreviewItem item = result.items().get(0);
        assertThat(item.duplicateStatus()).isEqualTo("NEW");
        assertThat(item.proposal().type()).isEqualTo("transfer");
        assertThat(item.proposal().targetAccountId()).isEqualTo(targetAccId);
        assertThat(item.matchedRules()).contains("Suica Transfer");
    }

    @Test
    void identicalCommitRetriesReuseReservationOwnerButChangedCommandsDoNot() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);
        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");
        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        MufgPreviewResult preview =
                service.preview(userId, accountId, BankSourceMode.STRICT, "csv".getBytes());
        String rowHash = canonicalizer.computeRowHash(row);
        when(sourceRegistry.reserveBatch(any(), any(), anyShort(), any(), any()))
                .thenReturn(new BatchReservationResult(List.of(), List.of(), List.of()));

        MufgCommitItemRequest original =
                new MufgCommitItemRequest("row-1", rowHash, "expense", null, null, "first", null);
        MufgCommitItemRequest changed =
                new MufgCommitItemRequest("row-1", rowHash, "expense", null, null, "changed", null);

        service.commit(
                userId,
                accountId,
                BankSourceMode.STRICT,
                preview.previewToken(),
                List.of(original),
                "SKIP");
        service.commit(
                userId,
                accountId,
                BankSourceMode.STRICT,
                preview.previewToken(),
                List.of(original),
                "SKIP");
        service.commit(
                userId, accountId, BankSourceMode.STRICT, preview.previewToken(), List.of(changed), "SKIP");

        ArgumentCaptor<String> ownerCaptor =
                ArgumentCaptor.forClass(String.class);
        verify(sourceRegistry, Mockito.times(3))
                .reserveBatch(eq(userId), eq(accountId), eq((short) 101), ownerCaptor.capture(), any());
        assertThat(ownerCaptor.getAllValues().get(0)).isEqualTo(ownerCaptor.getAllValues().get(1));
        assertThat(ownerCaptor.getAllValues().get(2)).isNotEqualTo(ownerCaptor.getAllValues().get(0));
    }

    @Test
    void previewResolvesProviderTemplateTargetToOwnedCompatibleAccount() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);
        UUID targetAccountId = UUID.randomUUID();
        AccountQueryService.AccountResult targetAccount =
                new AccountQueryService.AccountResult(
                        targetAccountId,
                        userId,
                        "Suica",
                        AccountType.EWALLET,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.SUICA);
        when(accountQueries.listByUser(any(AccountQueryService.ListAccountsQuery.class)))
                .thenReturn(List.of(targetAccount));

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");
        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        BankImportRule templateRule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        (short) 101,
                        null,
                        "Suica Transfer",
                        true,
                        10,
                        new RuleCondition.Leaf("details", "contains", "スイカ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET,
                                null,
                                null,
                                AccountProvider.SUICA.code(),
                                RuleApplicationMode.AUTO),
                        null,
                        null);
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(templateRule), null, templateRule));

        MufgPreviewResult result =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.proposal().type()).isEqualTo("transfer");
                            assertThat(item.proposal().targetAccountId()).isEqualTo(targetAccountId);
                        });
    }

    @Test
    void previewDoesNotAutoApplySuggestTransferRules() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);
        UUID targetAccountId = UUID.randomUUID();
        AccountQueryService.AccountResult targetAccount =
                new AccountQueryService.AccountResult(
                        targetAccountId,
                        userId,
                        "Paidy",
                        AccountType.CARD,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.PAIDY);
        when(accountQueries.listByUser(any(AccountQueryService.ListAccountsQuery.class)))
                .thenReturn(List.of(targetAccount));

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "ペイディ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "ペイディ");
        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        BankImportRule suggestRule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        (short) 101,
                        null,
                        "Paidy Settlement",
                        true,
                        10,
                        new RuleCondition.Leaf("details", "contains", "ペイディ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET,
                                null,
                                null,
                                AccountProvider.PAIDY.code(),
                                RuleApplicationMode.SUGGEST),
                        null,
                        null);
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(suggestRule), null, suggestRule));

        MufgPreviewResult result =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.proposal().type()).isEqualTo("expense");
                            assertThat(item.proposal().targetAccountId()).isNull();
                        });
    }

    @Test
    void previewIgnoresAutoCategoryRuleWhenCategoryDirectionDoesNotMatch() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);
        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "食料品",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "食料品");
        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        UUID incomeCategoryId = UUID.randomUUID();
        BankImportRule rule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        (short) 101,
                        null,
                        "Income category",
                        true,
                        10,
                        new RuleCondition.Leaf("details", "contains", "食料品", null),
                        new RuleAction(
                                RuleActionKind.CATEGORY, incomeCategoryId, null, null, RuleApplicationMode.AUTO),
                        null,
                        null);
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(rule), rule, null));
        when(categoryQueries.listByUser(new ListCategoriesQuery(userId)))
                .thenReturn(List.of(category(incomeCategoryId, CategoryType.INCOME)));

        MufgPreviewResult result =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        assertThat(result.items())
                .singleElement()
                .satisfies(item -> assertThat(item.proposal().categoryId()).isNull());
    }

    @Test
    void previewDoesNotApplyAutoTransferRuleToIncomeRows() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);
        UUID targetAccountId = UUID.randomUUID();
        AccountQueryService.AccountResult targetAccount =
                new AccountQueryService.AccountResult(
                        targetAccountId,
                        userId,
                        "Suica",
                        AccountType.EWALLET,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.SUICA);
        when(accountQueries.listByUser(any(AccountQueryService.ListAccountsQuery.class)))
                .thenReturn(List.of(targetAccount));
        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "返金",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("100418"),
                        "memo1",
                        null,
                        "入金",
                        new BigDecimal("1000"),
                        "income",
                        "スイカ");
        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        BankImportRule rule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        (short) 101,
                        null,
                        "Suica transfer",
                        true,
                        10,
                        new RuleCondition.Leaf("details", "contains", "スイカ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET,
                                null,
                                null,
                                AccountProvider.SUICA.code(),
                                RuleApplicationMode.AUTO),
                        null,
                        null);
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(rule), null, rule));

        MufgPreviewResult result =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.proposal().type()).isEqualTo("income");
                            assertThat(item.proposal().targetAccountId()).isNull();
                        });
    }

    @Test
    void previewIgnoresExplicitTransferTargetWhenItIsNotSameCurrency() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);
        UUID targetAccountId = UUID.randomUUID();
        AccountQueryService.AccountResult targetAccount =
                new AccountQueryService.AccountResult(
                        targetAccountId,
                        userId,
                        "USD wallet",
                        AccountType.CASH,
                        Currency.USD,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        null);
        when(accountQueries.listByUser(any(AccountQueryService.ListAccountsQuery.class)))
                .thenReturn(List.of(targetAccount));
        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");
        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        BankImportRule rule =
                new BankImportRule(
                        UUID.randomUUID(),
                        userId,
                        (short) 101,
                        null,
                        "Explicit target",
                        true,
                        10,
                        new RuleCondition.Leaf("details", "contains", "スイカ", null),
                        new RuleAction(
                                RuleActionKind.TRANSFER_TARGET,
                                null,
                                targetAccountId,
                                null,
                                RuleApplicationMode.AUTO),
                        null,
                        null);
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(rule), null, rule));

        MufgPreviewResult result =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.proposal().type()).isEqualTo("expense");
                            assertThat(item.proposal().targetAccountId()).isNull();
                        });
    }

    private static CategoryResult category(UUID id, CategoryType type) {
        return new CategoryResult(
                id, UUID.randomUUID(), "Category", type, null, 0, "dots", "#9ca3af");
    }

    @Test
    void commitRejectsTamperedSourceHashAndIgnoresClientBankFields() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenAnswer(
                        invocation -> {
                            List<?> items = invocation.getArgument(4);
                            assertThat(items).hasSize(1);
                            BankSourceRegistry.SourceReservationItem resItem =
                                    (BankSourceRegistry.SourceReservationItem) items.get(0);
                            assertThat(resItem.sourceDocumentId()).isEqualTo(trustedDocId);
                            assertThat(resItem.sourceRowHash()).isEqualTo(trustedRowHash);
                            assertThat(resItem.payload()).containsEntry("date", "2026-07-02");
                            assertThat(resItem.payload()).containsEntry("paymentAmount", "1000");
                            assertThat(resItem.payload()).containsKey("depositAmount");
                            assertThat(resItem.payload()).containsKey("fundsStatus");
                            return new BatchReservationResult(List.of(trustedDocId), List.of(), List.of());
                        });

        UUID txId = UUID.randomUUID();
        when(transactionCommands.recordImportedTransaction(
                        any(RecordImportedTransactionCommand.class)))
                .thenAnswer(
                        invocation -> {
                            RecordImportedTransactionCommand cmd = invocation.getArgument(0);
                            assertThat(cmd.transactionDate()).isEqualTo(LocalDate.of(2026, 7, 2));
                            assertThat(cmd.money().amount()).isEqualByComparingTo("1000");
                            assertThat(cmd.counterpartyName()).isEqualTo("スイカ");
                            return txId;
                        });

        when(sourceRegistry.finalizeBatch(any(), any())).thenReturn(1);

        // Client attempts to send forged bank fields and fake sourceRowHash
        MufgCommitItemRequest tamperedItem =
                new MufgCommitItemRequest(
                        "row-1",
                        "fake-forged-row-hash",
                        "expense",
                        null,
                        null,
                        "legit note",
                        new MufgCsvPreviewItem.BankFields(
                                LocalDate.of(2026, 9, 9),
                                "HACKED",
                                "FAKE",
                                "FAKE COUNTERPARTY",
                                new BigDecimal("999999"),
                                "振替支払い",
                                new BigDecimal("0")));

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(tamperedItem)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SOURCE_INTEGRITY_ERROR");
        verify(sourceRegistry, never()).reserveBatch(any(), any(), anyShort(), any(), any());
    }

    @Test
    void commitRejectsUnknownOrTamperedRowId() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(eq(userId), eq(accountId), eq((short) 101), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        MufgCommitItemRequest invalidItem =
                new MufgCommitItemRequest("row-999", "some-hash", "expense", null, null, null, null);

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(invalidItem)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UNKNOWN_ROW_ID");
    }

    @Test
    void commitRejectsMismatchedSourceModeOrAccount() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        MufgCommitItemRequest item =
                new MufgCommitItemRequest("row-1", "hash", "expense", null, null, null, null);

        // Mismatched mode: preview was STRICT, commit passes FLEXIBLE
        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.FLEXIBLE,
                                        previewResult.previewToken(),
                                        List.of(item)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void commitExecutesLedgerBatchInTransactionAndReleasesMongoBatchOnPostgresRollback() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenReturn(new BatchReservationResult(List.of(trustedDocId), List.of(), List.of()));

        // Simulate Postgres ledger failure during batch transaction
        when(transactionCommands.recordImportedTransaction(any()))
                .thenThrow(new IllegalStateException("Postgres disk full / write constraint violation"));

        MufgCommitItemRequest item =
                new MufgCommitItemRequest("row-1", trustedRowHash, "expense", null, null, null, null);

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(item)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Postgres disk full");

        // Must release Mongo reservation batch
        verify(sourceRegistry).releaseBatch(any());
        // Must NOT finalize Mongo
        verify(sourceRegistry, never()).finalizeBatch(any(), any());
    }

    @Test
    void commitRollsBackAndReleasesBatchWhenFinalReservationFenceIsLost() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());
        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenReturn(new BatchReservationResult(List.of(trustedDocId), List.of(), List.of()));
        when(transactionCommands.recordImportedTransaction(any())).thenReturn(UUID.randomUUID());
        when(sourceRegistry.renewBatch(any(), eq(List.of(trustedDocId)))).thenReturn(false);

        MufgCommitItemRequest item =
                new MufgCommitItemRequest("row-1", trustedRowHash, "expense", null, null, null, null);

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(item)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IMPORT_RESERVATION_LOST");

        verify(sourceRegistry).releaseBatch(any());
        verify(sourceRegistry, never()).finalizeBatch(any(), any());
    }

    @Test
    void commitEditedTransferUsesRecordTransferCommandAndSavesFlexibleSourceMetadata() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        UUID targetAccountId = UUID.randomUUID();
        AccountResult suicaAccount =
                new AccountResult(
                        targetAccountId,
                        userId,
                        "Suica Card",
                        AccountType.EWALLET,
                        Currency.JPY,
                        null,
                        null,
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.SUICA);
        when(accountQueries.getOwned(userId, targetAccountId)).thenReturn(suicaAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenReturn(new BatchReservationResult(List.of(trustedDocId), List.of(), List.of()));

        UUID transferTxId = UUID.randomUUID();
        when(transactionCommands.recordTransfer(any(RecordTransferCommand.class)))
                .thenAnswer(
                        invocation -> {
                            RecordTransferCommand cmd = invocation.getArgument(0);
                            assertThat(cmd.fromAccountId()).isEqualTo(accountId);
                            assertThat(cmd.toAccountId()).isEqualTo(targetAccountId);
                            assertThat(cmd.amount()).isEqualByComparingTo("1000");
                            assertThat(cmd.txnDate()).isEqualTo(LocalDate.of(2026, 7, 2));
                            assertThat(cmd.source()).isNotNull();
                            assertThat(cmd.source().providerCode()).isEqualTo((short) 101);
                            assertThat(cmd.source().providerAccountRef()).isEqualTo(accountId.toString());
                            assertThat(cmd.source().sourceDocumentRef()).isEqualTo(trustedDocId);
                            assertThat(cmd.source().sourceMode()).isEqualTo((short) 2);
                            return new TransactionCommandResult(
                                    transferTxId, "mufg-transfer-" + trustedDocId, OffsetDateTime.now());
                        });

        when(sourceRegistry.finalizeBatch(any(), any())).thenReturn(1);

        MufgCommitItemRequest item =
                new MufgCommitItemRequest(
                        "row-1", trustedRowHash, "transfer", null, targetAccountId, "Charge Suica", null);

        MufgCommitResult commitResult =
                service.commit(
                        userId, accountId, BankSourceMode.STRICT, previewResult.previewToken(), List.of(item));

        assertThat(commitResult.committedCount()).isEqualTo(1);
        assertThat(commitResult.transactionIds()).containsExactly(transferTxId);

        verify(transactionCommands)
                .recordTransfer(
                        argThat(
                                cmd ->
                                        cmd.source() != null
                                                && cmd.source().providerCode() == (short) 101
                                                && accountId.toString().equals(cmd.source().providerAccountRef())
                                                && trustedDocId.equals(cmd.source().sourceDocumentRef())
                                                && cmd.source().sourceMode() == (short) 2));
    }

    @Test
    void commitTransferRejectsTargetAccountWhenSameAsSource() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenReturn(new BatchReservationResult(List.of(trustedDocId), List.of(), List.of()));

        // Target account is the same as source account
        MufgCommitItemRequest item =
                new MufgCommitItemRequest(
                        "row-1", trustedRowHash, "transfer", null, accountId, "Self transfer", null);

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(item)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Transfer accounts must be different");

        verify(sourceRegistry, never()).reserveBatch(any(), any(), anyShort(), any(), any());
    }

    @Test
    void commitValidatesCategoryOwnership() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スーパー",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スーパー");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        UUID unownedCategoryId = UUID.randomUUID();
        doThrow(new NotFoundException("Category not found"))
                .when(transactionCommands)
                .validateCategory(new ValidateTransactionCategoryCommand(userId, unownedCategoryId));

        MufgCommitItemRequest item =
                new MufgCommitItemRequest(
                        "row-1", trustedRowHash, "expense", unownedCategoryId, null, null, null);

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(item)))
                .isInstanceOf(NotFoundException.class);

        verify(sourceRegistry, never()).reserveBatch(any(), any(), anyShort(), any(), any());
    }

    @Test
    void commitExposesSourceRecoveryPendingWhenMongoFinalizationIsIncomplete() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スイカ",
                        new BigDecimal("1000"),
                        null,
                        new BigDecimal("99418"),
                        "memo1",
                        null,
                        "振替支払い",
                        new BigDecimal("1000"),
                        "expense",
                        "スイカ");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv content".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenReturn(new BatchReservationResult(List.of(trustedDocId), List.of(), List.of()));

        UUID txId = UUID.randomUUID();
        when(transactionCommands.recordImportedTransaction(
                        any(RecordImportedTransactionCommand.class)))
                .thenAnswer(
                        invocation -> {
                            RecordImportedTransactionCommand command = invocation.getArgument(0);
                            assertThat(command.source().sourceMode()).isEqualTo((short) 1);
                            return txId;
                        });

        // Mongo finalization fails with network error
        when(sourceRegistry.finalizeBatch(any(), any()))
                .thenThrow(new RuntimeException("Mongo connection timeout"));

        MufgCommitItemRequest item =
                new MufgCommitItemRequest("row-1", trustedRowHash, "expense", null, null, null, null);

        MufgCommitResult commitResult =
                service.commit(
                        userId, accountId, BankSourceMode.STRICT, previewResult.previewToken(), List.of(item));

        assertThat(commitResult.committedCount()).isEqualTo(1);
        assertThat(commitResult.sourceRecoveryPending()).isTrue();
        assertThat(commitResult.transactionIds()).containsExactly(txId);
    }

    @Test
    void resetFromSourceRestoresOriginalPayload() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        UUID txId = UUID.randomUUID();
        String sourceDocId = "doc-123";
        Map<String, Object> payload =
                Map.of(
                        "date", "2026-07-02",
                        "summary", "デビット1",
                        "details", "スイカ",
                        "paymentAmount", "1000",
                        "runningBalance", "99418",
                        "direction", "振替支払い");

        when(transactionQueries.findOwnedSource(userId, txId))
                .thenReturn(Optional.of(new TransactionSource((short) 101, sourceDocId, (short) 2)));
        when(sourceRegistry.loadSourcePayload(userId, accountId, (short) 101, sourceDocId))
                .thenReturn(Optional.of(payload));

        service.resetFromSource(userId, accountId, txId, sourceDocId);

        verify(transactionCommands)
                .resetImportedTransaction(
                        new ResetImportedTransactionCommand(
                                userId,
                                txId,
                                accountId,
                                LocalDate.of(2026, 7, 2),
                                new BigDecimal("1000"),
                                TransactionType.EXPENSE,
                                "スイカ",
                                "デビット1 / スイカ"));
    }

    @Test
    void resetFromSourceRemainsUsableAfterClearingProvider() {
        AccountResult accountWithoutProvider =
                new AccountResult(
                        accountId,
                        userId,
                        "MUFG Main",
                        AccountType.BANK,
                        Currency.JPY,
                        null,
                        null,
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        null);
        when(accountQueries.getOwned(userId, accountId)).thenReturn(accountWithoutProvider);
        UUID txId = UUID.randomUUID();
        String sourceDocId = "doc-provider-cleared";
        Map<String, Object> payload =
                Map.of(
                        "date", "2026-07-02",
                        "summary", "デビット1",
                        "details", "スイカ",
                        "paymentAmount", "1000",
                        "direction", "振替支払い");
        when(transactionQueries.findOwnedSource(userId, txId))
                .thenReturn(Optional.of(new TransactionSource((short) 101, sourceDocId, (short) 2)));
        when(sourceRegistry.loadSourcePayload(userId, accountId, (short) 101, sourceDocId))
                .thenReturn(Optional.of(payload));

        service.resetFromSource(userId, accountId, txId, sourceDocId);

        verify(transactionCommands)
                .resetImportedTransaction(
                        new ResetImportedTransactionCommand(
                                userId,
                                txId,
                                accountId,
                                LocalDate.of(2026, 7, 2),
                                new BigDecimal("1000"),
                                TransactionType.EXPENSE,
                                "スイカ",
                                "デビット1 / スイカ"));
    }

    @Test
    void resetFromSourceUsesPersistedOriginalAccountWhenTransactionWasMoved() {
        UUID currentAccountId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        String sourceDocId = "doc-original-account";
        AccountResult sourceAccount =
                new AccountResult(
                        sourceAccountId,
                        userId,
                        "MUFG Source",
                        AccountType.BANK,
                        Currency.JPY,
                        null,
                        null,
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.MUFG);
        Map<String, Object> payload =
                Map.of(
                        "date", "2026-07-02",
                        "summary", "デビット1",
                        "details", "スイカ",
                        "paymentAmount", "1000",
                        "direction", "振替支払い");
        TransactionSource source =
                new TransactionSource(
                        "bank_csv",
                        "mufg",
                        sourceAccountId.toString(),
                        sourceDocId,
                        null,
                        null,
                        null,
                        null,
                        sourceDocId,
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        (short) 101,
                        sourceDocId,
                        (short) 2);

        when(transactionQueries.findOwnedSource(userId, txId)).thenReturn(Optional.of(source));
        when(accountQueries.getOwned(userId, sourceAccountId)).thenReturn(sourceAccount);
        when(sourceRegistry.loadSourcePayload(userId, sourceAccountId, (short) 101, sourceDocId))
                .thenReturn(Optional.of(payload));

        service.resetFromSource(userId, currentAccountId, txId, sourceDocId);

        verify(sourceRegistry).loadSourcePayload(userId, sourceAccountId, (short) 101, sourceDocId);
        verify(transactionCommands)
                .resetImportedTransaction(
                        new ResetImportedTransactionCommand(
                                userId,
                                txId,
                                sourceAccountId,
                                LocalDate.of(2026, 7, 2),
                                new BigDecimal("1000"),
                                TransactionType.EXPENSE,
                                "スイカ",
                                "デビット1 / スイカ"));
    }

    @Test
    void resetFromSourceRestoresIncomeFromDepositAmount() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        UUID txId = UUID.randomUUID();
        String sourceDocId = "doc-salary-1";
        Map<String, Object> payload =
                Map.of(
                        "date", "2026-07-25",
                        "summary", "振込",
                        "details", "カイシャ",
                        "depositAmount", "300000",
                        "runningBalance", "400000",
                        "direction", "入金");

        when(transactionQueries.findOwnedSource(userId, txId))
                .thenReturn(Optional.of(new TransactionSource((short) 101, sourceDocId, (short) 2)));
        when(sourceRegistry.loadSourcePayload(userId, accountId, (short) 101, sourceDocId))
                .thenReturn(Optional.of(payload));

        service.resetFromSource(userId, accountId, txId, sourceDocId);

        verify(transactionCommands)
                .resetImportedTransaction(
                        new ResetImportedTransactionCommand(
                                userId,
                                txId,
                                accountId,
                                LocalDate.of(2026, 7, 25),
                                new BigDecimal("300000"),
                                TransactionType.INCOME,
                                "カイシャ",
                                "振込 / カイシャ"));
    }

    @Test
    void commitRejectsUnsupportedTransactionType() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 1),
                        "利息",
                        null,
                        null,
                        new BigDecimal("5"),
                        new BigDecimal("100000"),
                        null,
                        null,
                        "入金",
                        new BigDecimal("5"),
                        "income",
                        null);

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);

        MufgCommitItemRequest invalidItem =
                new MufgCommitItemRequest("row-1", trustedRowHash, "refund", null, null, null, null);

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.STRICT,
                                        previewResult.previewToken(),
                                        List.of(invalidItem)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("INVALID_TYPE");
    }

    @Test
    void commitDerivesFlexibleProvenanceWhenStrictPreviewFieldsAreEdited() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スーパー",
                        new BigDecimal("1500"),
                        null,
                        new BigDecimal("98500"),
                        null,
                        null,
                        "振替支払い",
                        new BigDecimal("1500"),
                        "expense",
                        "スーパー");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.STRICT, "dummy csv".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);
        String trustedDocId =
                canonicalizer.computeDocumentId(userId, accountId, (short) 101, trustedRowHash);

        when(sourceRegistry.reserveBatch(eq(userId), eq(accountId), eq((short) 101), any(), any()))
                .thenAnswer(
                        invocation -> {
                            List<?> items = invocation.getArgument(4);
                            BankSourceRegistry.SourceReservationItem resItem =
                                    (BankSourceRegistry.SourceReservationItem) items.get(0);
                            // Immutability check: Mongo reservation MUST have raw CSV values (1500), not override
                            // (1800)
                            assertThat(resItem.payload()).containsEntry("paymentAmount", "1500");
                            assertThat(resItem.payload()).containsEntry("date", "2026-07-02");
                            return new BatchReservationResult(List.of(trustedDocId), List.of(), List.of());
                        });

        UUID txId = UUID.randomUUID();
        when(transactionCommands.recordImportedTransaction(
                        any(RecordImportedTransactionCommand.class)))
                .thenAnswer(
                        invocation -> {
                            RecordImportedTransactionCommand cmd = invocation.getArgument(0);
                            // Effective override values used for Postgres transaction
                            assertThat(cmd.transactionDate()).isEqualTo(LocalDate.of(2026, 7, 3));
                            assertThat(cmd.money().amount()).isEqualByComparingTo("1800");
                            assertThat(cmd.counterpartyName()).isEqualTo("ライフ スーパー");
                            assertThat(cmd.source().sourceMode()).isEqualTo((short) 2);
                            return txId;
                        });

        when(sourceRegistry.finalizeBatch(any(), any())).thenReturn(1);

        MufgCommitItemRequest flexibleItem =
                new MufgCommitItemRequest(
                        "row-1",
                        trustedRowHash,
                        "expense",
                        null,
                        null,
                        "User note",
                        new MufgCsvPreviewItem.BankFields(
                                LocalDate.of(2026, 7, 3),
                                "デビット１",
                                "スーパー",
                                "ライフ スーパー",
                                new BigDecimal("1800"),
                                "振替支払い",
                                new BigDecimal("98200")));

        MufgCommitResult commitResult =
                service.commit(
                        userId,
                        accountId,
                        BankSourceMode.STRICT,
                        previewResult.previewToken(),
                        List.of(flexibleItem));

        assertThat(commitResult.committedCount()).isEqualTo(1);
        assertThat(commitResult.transactionIds()).containsExactly(txId);
    }

    @Test
    void commitFlexibleRejectsInvalidOverrideAmount() {
        when(accountQueries.getOwned(userId, accountId)).thenReturn(mufgAccount);

        MufgCsvRow row =
                new MufgCsvRow(
                        1,
                        LocalDate.of(2026, 7, 2),
                        "デビット１",
                        "スーパー",
                        new BigDecimal("1500"),
                        null,
                        new BigDecimal("98500"),
                        null,
                        null,
                        "振替支払い",
                        new BigDecimal("1500"),
                        "expense",
                        "スーパー");

        when(parser.parse(any())).thenReturn(new MufgCsvParseResult(List.of(row), List.of()));
        when(sourceRegistry.checkDuplicates(any(), any(), anyShort(), any()))
                .thenReturn(new DuplicateCheckResult(Map.of()));
        when(ruleService.matchRules(any(), any(), any()))
                .thenReturn(new RuleMatchResult(List.of(), null, null));

        MufgPreviewResult previewResult =
                service.preview(userId, accountId, BankSourceMode.FLEXIBLE, "dummy csv".getBytes());

        String trustedRowHash = canonicalizer.computeRowHash(row);

        MufgCommitItemRequest invalidItem =
                new MufgCommitItemRequest(
                        "row-1",
                        trustedRowHash,
                        "expense",
                        null,
                        null,
                        "User note",
                        new MufgCsvPreviewItem.BankFields(
                                LocalDate.of(2026, 7, 3),
                                "デビット１",
                                "スーパー",
                                "ライフ スーパー",
                                new BigDecimal("-500"),
                                "振替支払い",
                                new BigDecimal("98200")));

        assertThatThrownBy(
                        () ->
                                service.commit(
                                        userId,
                                        accountId,
                                        BankSourceMode.FLEXIBLE,
                                        previewResult.previewToken(),
                                        List.of(invalidItem)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("INVALID_AMOUNT");
    }
}
