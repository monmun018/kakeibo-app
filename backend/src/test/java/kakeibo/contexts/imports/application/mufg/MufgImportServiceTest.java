package kakeibo.contexts.imports.application.mufg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.DuplicateCheckResult;
import kakeibo.contexts.imports.application.rules.BankImportRuleService;
import kakeibo.contexts.imports.application.rules.BankImportRuleService.RuleMatchResult;
import kakeibo.contexts.imports.domain.mufg.MufgCsvParseResult;
import kakeibo.contexts.imports.domain.mufg.MufgCsvPreviewItem;
import kakeibo.contexts.imports.domain.mufg.MufgCsvRow;
import kakeibo.contexts.imports.domain.mufg.MufgSourceNormalizer;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.RuleAction;
import kakeibo.contexts.imports.domain.rules.RuleActionKind;
import kakeibo.contexts.imports.domain.rules.RuleApplicationMode;
import kakeibo.contexts.imports.domain.rules.RuleCondition;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.infrastructure.csv.mufg.MufgCsvParser;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandService;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MufgImportServiceTest {

  private final MufgCsvParser parser = mock(MufgCsvParser.class);
  private final MufgSourceNormalizer canonicalizer = new MufgSourceNormalizer();
  private final BankSourceRegistryPort sourceRegistry = mock(BankSourceRegistryPort.class);
  private final BankImportRuleService ruleService = mock(BankImportRuleService.class);
  private final AccountRepository accounts = mock(AccountRepository.class);
  private final AccountQueryService accountQueries = mock(AccountQueryService.class);
  private final TransactionCommandService transactionCommandService =
      mock(TransactionCommandService.class);

  private MufgImportService service;

  private final UUID userId = UUID.randomUUID();
  private final UUID accountId = UUID.randomUUID();
  private final WalletAccount mufgAccount =
      new WalletAccount(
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
            accounts,
            accountQueries,
            transactionCommandService,
            "test-token-secret-with-sufficient-length-32-bytes");
  }

  @Test
  void previewParsesCsvMatchesRulesAndChecksDuplicates() {
    when(accounts.requireOwned(userId, accountId)).thenReturn(mufgAccount);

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
    when(ruleService.matchRules(eq(userId), eq((short) 101), eq(accountId), any(), any()))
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
  void resetFromSourceRestoresOriginalPayload() {
    when(accounts.requireOwned(userId, accountId)).thenReturn(mufgAccount);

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

    when(sourceRegistry.loadSourcePayload(userId, accountId, (short) 101, sourceDocId))
        .thenReturn(Optional.of(payload));

    service.resetFromSource(userId, accountId, txId, sourceDocId);

    verify(transactionCommandService)
        .resetTransactionFromSource(
            eq(userId),
            eq(txId),
            eq(LocalDate.of(2026, 7, 2)),
            eq(new BigDecimal("1000")),
            eq("スイカ"),
            eq("デビット1 / スイカ"));
  }
}
