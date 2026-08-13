package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository.CategorySnapshot;
import kakeibo.contexts.reporting.application.MonthlySnapshotRepository.CurrencySnapshot;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Query service for monthly summary reporting using snapshot-first reads with read-model fallback.
 */
@Service
public class MonthlySummaryQueryService {

  private final MonthlySnapshotCommandService monthlySnapshotCommandService;
  private final ReportingQueryRepository reportingQueryRepository;
  private final ReportingCategoryQuery reportingCategoryQuery;
  private final FxConversionService fxConversionService;
  private final IdentityUserDirectory identityUserDirectory;

  public MonthlySummaryQueryService(
      MonthlySnapshotCommandService monthlySnapshotCommandService,
      ReportingQueryRepository reportingQueryRepository,
      ReportingCategoryQuery reportingCategoryQuery,
      FxConversionService fxConversionService,
      IdentityUserDirectory identityUserDirectory) {
    this.monthlySnapshotCommandService = monthlySnapshotCommandService;
    this.reportingQueryRepository = reportingQueryRepository;
    this.reportingCategoryQuery = reportingCategoryQuery;
    this.fxConversionService = fxConversionService;
    this.identityUserDirectory = identityUserDirectory;
  }

  /**
   * Computes monthly currency summaries and base-currency grand totals for a calendar month.
   *
   * @param userId user identifier
   * @param month target calendar month
   * @return monthly summary result with per-currency and base totals
   */
  @Transactional(readOnly = true)
  public MonthlySummaryResult monthlySummary(UUID userId, YearMonth month) {
    List<CurrencySnapshot> currencySnapshots =
        monthlySnapshotCommandService.currencySnapshots(userId, month);
    List<CurrencySummaryResult> summaries =
        currencySnapshots.isEmpty()
            ? monthlySummaryFromReadModel(userId, month)
            : monthlySummaryFromSnapshots(userId, month, currencySnapshots);
    return withBaseTotals(userId, summaries);
  }

  private String resolveBaseCurrency(UUID userId) {
    return identityUserDirectory
        .findUserById(userId)
        .map(
            user ->
                user.baseCurrency() != null && !user.baseCurrency().isBlank()
                    ? user.baseCurrency().trim().toUpperCase()
                    : fxConversionService.baseCurrency())
        .orElseGet(fxConversionService::baseCurrency);
  }

  private MonthlySummaryResult withBaseTotals(UUID userId, List<CurrencySummaryResult> summaries) {
    String baseCurrency = resolveBaseCurrency(userId);
    BigDecimal totalIncome = BigDecimal.ZERO;
    BigDecimal totalExpense = BigDecimal.ZERO;
    for (CurrencySummaryResult summary : summaries) {
      String currencyCode = summary.currency().code();
      totalIncome =
          totalIncome.add(
              fxConversionService.convert(safe(summary.incomeTotal()), currencyCode, baseCurrency));
      totalExpense =
          totalExpense.add(
              fxConversionService.convert(
                  safe(summary.expenseTotal()), currencyCode, baseCurrency));
    }
    return new MonthlySummaryResult(summaries, baseCurrency, totalIncome, totalExpense);
  }

  private List<CurrencySummaryResult> monthlySummaryFromSnapshots(
      UUID userId, YearMonth month, List<CurrencySnapshot> currencySnapshots) {
    List<CategorySnapshot> categorySnapshots =
        monthlySnapshotCommandService.categorySnapshots(userId, month);
    Map<String, List<CategorySummaryResult>> byCurrency =
        categorySnapshots.stream()
            .collect(
                Collectors.groupingBy(
                    CategorySnapshot::currency,
                    Collectors.mapping(
                        snapshot ->
                            new CategorySummaryResult(
                                snapshot.categoryId().toString(),
                                snapshot.categoryName(),
                                CategoryType.of(snapshot.categoryType()),
                                snapshot.totalAmount()),
                        Collectors.toList())));

    return currencySnapshots.stream()
        .map(
            snapshot -> {
              BigDecimal income = safe(snapshot.incomeTotal());
              BigDecimal expense = safe(snapshot.expenseTotal());
              BigDecimal balance = income.subtract(expense);
              List<CategorySummaryResult> categorySummaries =
                  byCurrency.getOrDefault(snapshot.currency(), List.of());
              return new CurrencySummaryResult(
                  Currency.of(snapshot.currency()), income, expense, balance, categorySummaries);
            })
        .toList();
  }

  private List<CurrencySummaryResult> monthlySummaryFromReadModel(UUID userId, YearMonth month) {
    LocalDate from = month.atDay(1);
    LocalDate to = month.atEndOfMonth();
    List<ReportingQueryRepository.ReportingTransactionRow> txs =
        reportingQueryRepository.findForMonth(userId, from, to);

    Map<UUID, ReportingCategoryQuery.CategoryView> categoriesById =
        reportingCategoryQuery.listByUser(userId).stream()
            .collect(
                Collectors.toMap(ReportingCategoryQuery.CategoryView::id, category -> category));

    Map<String, List<ReportingQueryRepository.ReportingTransactionRow>> byCurrency =
        txs.stream().collect(Collectors.groupingBy(tx -> tx.currency().code()));

    return byCurrency.entrySet().stream()
        .map(
            entry -> {
              String currency = entry.getKey();
              List<ReportingQueryRepository.ReportingTransactionRow> currencyTxs = entry.getValue();

              BigDecimal income =
                  currencyTxs.stream()
                      .filter(tx -> projectionType(tx.type()) == TransactionType.INCOME)
                      .map(ReportingQueryRepository.ReportingTransactionRow::amount)
                      .reduce(BigDecimal.ZERO, BigDecimal::add);

              BigDecimal expense =
                  currencyTxs.stream()
                      .filter(tx -> projectionType(tx.type()) == TransactionType.EXPENSE)
                      .map(ReportingQueryRepository.ReportingTransactionRow::amount)
                      .map(BigDecimal::abs)
                      .reduce(BigDecimal.ZERO, BigDecimal::add);

              Map<UUID, CategorySummaryResult> byCategory = new LinkedHashMap<>();
              for (ReportingQueryRepository.ReportingTransactionRow tx : currencyTxs) {
                if (tx.categoryId() == null) {
                  continue;
                }
                ReportingCategoryQuery.CategoryView category = categoriesById.get(tx.categoryId());
                String categoryName = category != null ? category.name() : "Unknown";
                CategoryType categoryType =
                    category != null
                        ? CategoryType.of(category.type())
                        : (projectionType(tx.type()) == TransactionType.EXPENSE
                            ? CategoryType.EXPENSE
                            : CategoryType.INCOME);
                CategorySummaryResult existing = byCategory.get(tx.categoryId());
                if (existing == null) {
                  byCategory.put(
                      tx.categoryId(),
                      new CategorySummaryResult(
                          tx.categoryId().toString(), categoryName, categoryType, tx.amount()));
                } else {
                  byCategory.put(
                      tx.categoryId(),
                      new CategorySummaryResult(
                          existing.categoryId(),
                          existing.name(),
                          existing.type(),
                          existing.total().add(tx.amount())));
                }
              }

              BigDecimal balance = income.subtract(expense);
              return new CurrencySummaryResult(
                  Currency.of(currency),
                  income,
                  expense,
                  balance,
                  List.copyOf(byCategory.values()));
            })
        .toList();
  }

  private BigDecimal safe(BigDecimal value) {
    return value != null ? value : BigDecimal.ZERO;
  }

  private TransactionType projectionType(String raw) {
    TransactionType type = TransactionType.fromString(raw);
    if (type == null) {
      throw new IllegalArgumentException("Unsupported transaction projection type: " + raw);
    }
    return type;
  }
}
