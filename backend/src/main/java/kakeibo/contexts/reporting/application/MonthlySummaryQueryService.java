package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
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

    private static final int TOP_CATEGORY_RANKING_LIMIT = 5;
    private static final String DEFAULT_CATEGORY_COLOR = "#94a3b8";
    private static final int SHARE_SCALE = 4;

    private final MonthlySnapshotCommandService monthlySnapshotCommandService;
    private final ReportingQueryRepository reportingQueryRepository;
    private final ReportingCategoryQuery reportingCategoryQuery;
    private final FxConversionService fxConversionService;
    private final IdentityUserDirectory identityUserDirectory;

    /** Creates the service with snapshot, read-model, category, FX, and identity collaborators. */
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

    /**
     * Enriches per-currency summaries with base-currency grand totals and top expense category
     * ranking.
     *
     * @param userId user identifier
     * @param summaries per-currency transaction and category totals
     * @return complete monthly summary with converted base totals and base category ranking
     */
    private MonthlySummaryResult withBaseTotals(UUID userId, List<CurrencySummaryResult> summaries) {
        // Step 1: Resolve user's configured base currency
        String baseCurrency = resolveBaseCurrency(userId);

        // Step 2: Convert and accumulate grand total income and expense in base currency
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

        // Step 3: Convert and aggregate expense category amounts in base currency
        Map<UUID, BigDecimal> categoryExpenseTotalsInBase = new LinkedHashMap<>();
        Map<UUID, String> fallbackCategoryNames = new LinkedHashMap<>();
        for (CurrencySummaryResult summary : summaries) {
            String sourceCurrency = summary.currency().code();
            for (CategorySummaryResult category : summary.byCategory()) {
                if (category.type() != CategoryType.EXPENSE
                        || category.categoryId() == null
                        || category.categoryId().isBlank()) {
                    continue;
                }
                UUID categoryId;
                try {
                    categoryId = UUID.fromString(category.categoryId());
                } catch (IllegalArgumentException e) {
                    continue;
                }
                BigDecimal expenseAmount = safe(category.total()).abs();
                BigDecimal convertedAmount =
                        fxConversionService.convert(expenseAmount, sourceCurrency, baseCurrency);
                categoryExpenseTotalsInBase.merge(categoryId, convertedAmount, BigDecimal::add);
                if (category.name() != null && !category.name().isBlank()) {
                    fallbackCategoryNames.putIfAbsent(categoryId, category.name());
                }
            }
        }

        // Step 4: Resolve category metadata (name and color) from user-owned category catalog
        Map<UUID, ReportingCategoryQuery.CategoryView> categoriesById =
                reportingCategoryQuery.listByUser(userId).stream()
                        .collect(
                                Collectors.toMap(
                                        ReportingCategoryQuery.CategoryView::id, cat -> cat, (first, second) -> first));

        // Step 5: Build base-currency category summaries with zero-safe share computation
        List<BaseCategorySummaryResult> categorySummaries = new ArrayList<>();
        for (Map.Entry<UUID, BigDecimal> entry : categoryExpenseTotalsInBase.entrySet()) {
            UUID categoryId = entry.getKey();
            BigDecimal totalInBase = entry.getValue();
            ReportingCategoryQuery.CategoryView view = categoriesById.get(categoryId);
            String name =
                    (view != null && view.name() != null && !view.name().isBlank())
                            ? view.name()
                            : fallbackCategoryNames.getOrDefault(categoryId, "Unknown");
            String color =
                    (view != null && view.color() != null && !view.color().isBlank())
                            ? view.color()
                            : DEFAULT_CATEGORY_COLOR;
            BigDecimal share =
                    (totalExpense.signum() == 0 || totalExpense.compareTo(BigDecimal.ZERO) == 0)
                            ? BigDecimal.ZERO
                            : totalInBase.divide(totalExpense, SHARE_SCALE, RoundingMode.HALF_UP);
            categorySummaries.add(
                    new BaseCategorySummaryResult(categoryId, name, color, totalInBase, share));
        }

        // Step 6: Rank descending by totalInBase, tie-break by name deterministically, and cap at top 5
        List<BaseCategorySummaryResult> categoryRankingInBase =
                categorySummaries.stream()
                        .sorted(
                                Comparator.comparing(
                                                BaseCategorySummaryResult::totalInBase, Comparator.reverseOrder())
                                        .thenComparing(
                                                BaseCategorySummaryResult::categoryName,
                                                Comparator.nullsLast(Comparator.naturalOrder()))
                                        .thenComparing(BaseCategorySummaryResult::categoryId))
                        .limit(TOP_CATEGORY_RANKING_LIMIT)
                        .toList();

        // Step 7: Return final combined monthly summary result
        return new MonthlySummaryResult(
                summaries, baseCurrency, totalIncome, totalExpense, categoryRankingInBase);
    }

    /** Groups pre-aggregated currency and category snapshots into per-currency monthly summaries. */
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

    /** Computes the monthly summary directly from transaction read-model rows when snapshots are absent. */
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
