package kakeibo.contexts.ledger.finance.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountArchivedException;
import kakeibo.contexts.ledger.account.application.AccountBalanceUpdater;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.category.domain.Category;
import kakeibo.contexts.ledger.category.domain.CategoryRepository;
import kakeibo.contexts.ledger.finance.application.FinanceRepository.*;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;
import kakeibo.contexts.ledger.finance.domain.FinanceBook.*;
import kakeibo.contexts.ledger.finance.domain.FinanceRules;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1;
import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;
import kakeibo.contexts.ledger.transaction.application.TransactionEvents;
import kakeibo.contexts.ledger.transaction.application.TransactionReportRebuildEvent;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.TransactionRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Atomic boundary for obligations, statement allocations and verified wallet reconciliations. */
@Service
public class FinanceService {
  private static final BigDecimal ZERO = BigDecimal.ZERO;
  private static final Set<String> ACTIONS =
      Set.of(
          "create_loan",
          "pay_loan",
          "archive_loan",
          "activate_card",
          "configure_card",
          "rebase_card",
          "close_statement",
          "reopen_statement",
          "pay_card",
          "reconcile",
          "transfer",
          "convert",
          "reverse");
  private static final Set<String> PREVIEW_REQUIRED =
      Set.of("activate_card", "rebase_card", "reconcile", "convert", "reverse", "reopen_statement");
  private final FinanceRepository repo;
  private final AccountRepository accounts;
  private final TransactionRepository transactions;
  private final AccountBalanceUpdater balances;
  private final CategoryRepository categories;
  private final TransactionEvents events;
  private final ApplicationEventPublisher publisher;
  private final ObjectMapper json;
  private final Clock clock;
  private final UuidGenerator ids;

  /** Uses Japan business dates for direct callers, independently of the UTC audit clock. */
  public FinanceService(
      FinanceRepository repo,
      AccountRepository accounts,
      TransactionRepository transactions,
      AccountBalanceUpdater balances,
      CategoryRepository categories,
      TransactionEvents events,
      ApplicationEventPublisher publisher,
      ObjectMapper json,
      Clock clock,
      UuidGenerator ids) {
    this(
        repo,
        accounts,
        transactions,
        balances,
        categories,
        events,
        publisher,
        json,
        clock,
        ids,
        "Asia/Tokyo");
  }

  /** Wires existing Ledger owners and an explicitly configured finance business timezone. */
  @org.springframework.beans.factory.annotation.Autowired
  public FinanceService(
      FinanceRepository repo,
      AccountRepository accounts,
      TransactionRepository transactions,
      AccountBalanceUpdater balances,
      CategoryRepository categories,
      TransactionEvents events,
      ApplicationEventPublisher publisher,
      ObjectMapper json,
      Clock clock,
      UuidGenerator ids,
      @org.springframework.beans.factory.annotation.Value("${app.finance.time-zone:Asia/Tokyo}")
          String timeZone) {
    this.repo = repo;
    this.accounts = accounts;
    this.transactions = transactions;
    this.balances = balances;
    this.categories = categories;
    this.events = events;
    this.publisher = publisher;
    this.json = json;
    this.clock = clock.withZone(java.time.ZoneId.of(timeZone));
    this.ids = ids;
  }

  /**
   * Returns obligations and checkpoints with live balances, allocations and stale-state warnings.
   */
  @Transactional(readOnly = true)
  public Summary summary(UUID user) {
    BookState state = repo.load(user, false);
    var facts = repo.facts(user);
    List<LoanView> loans =
        state.book().loans().stream()
            .map(
                l ->
                    new LoanView(
                        l.id(),
                        l.counterparty(),
                        l.direction(),
                        l.currency(),
                        l.openedOn(),
                        l.dueDate(),
                        l.openingPrincipal(),
                        l.outstanding(),
                        l.archived(),
                        l.events()))
            .toList();
    List<CardView> cards =
        state.book().cards().stream().map(c -> cardView(user, c, facts)).toList();
    List<ReconciliationView> checks =
        state.book().reconciliations().stream()
            .map(
                r -> {
                  WalletAccount a = accounts.requireOwned(user, r.accountId());
                  return new ReconciliationView(
                      r, !r.reversed() && !r.revision().equals(accountRevision(a, facts)));
                })
            .toList();
    var operations =
        repo.operations(user).stream()
            .map(
                r ->
                    new OperationView(
                        r.id(),
                        r.action(),
                        r.createdAt(),
                        r.transactionIds(),
                        Set.of(
                                    "create_loan",
                                    "pay_loan",
                                    "pay_card",
                                    "reconcile",
                                    "transfer",
                                    "convert")
                                .contains(r.action())
                            && !state.book().reversedOperations().contains(r.id())))
            .toList();
    return new Summary(
        state.version(), loans, cards, checks, state.book().reversedOperations(), operations);
  }

  /** Builds a revision-bound monetary preview without accepting any money-changing command. */
  @Transactional(readOnly = true)
  public Preview preview(UUID user, String action, FinanceCommand c) {
    validate(action, c);
    BookState state = repo.load(user, false);
    version(c, state);
    var facts = repo.facts(user);
    WalletAccount a = c.accountId() == null ? null : active(user, c.accountId());
    BigDecimal expected = a == null ? ZERO : posted(a, facts, today());
    BigDecimal actual = c.amount() == null ? expected : c.amount();
    if ("reconcile".equals(action)) {
      requireMoneyAccount(a, state.book());
      FinanceRules.money(actual, a.currency().code(), true);
    }
    if ("pay_loan".equals(action))
      FinanceRules.afterRepayment(loan(state.book(), c.targetId()).outstanding(), c.amount());
    if ("convert".equals(action)) convertible(user, c, facts);
    if ("reverse".equals(action))
      repo.operation(user, c.targetId())
          .orElseThrow(() -> new NotFoundException("Operation not found"));
    BigDecimal pending =
        a == null
            ? ZERO
            : effectTotal(
                a.id(), facts.stream().filter(f -> "pending".equals(f.postingStatus())).toList());
    BigDecimal future =
        a == null
            ? ZERO
            : effectTotal(
                a.id(),
                facts.stream()
                    .filter(f -> "posted".equals(f.postingStatus()) && f.date().isAfter(today()))
                    .toList());
    return new Preview(
        state.version(),
        token(user, action, c, state, facts),
        c.accountId(),
        expected,
        actual,
        FinanceRules.reconciliationDelta(expected, actual),
        a == null ? ZERO : a.currentBalance(),
        pending,
        future,
        previewEffects(user, action, c, state.book(), facts, expected));
  }

  /**
   * Applies one idempotent, versioned finance operation and all of its Ledger effects atomically.
   */
  @Transactional
  public Receipt execute(UUID user, String action, FinanceCommand c) {
    validate(action, c);
    // Step 1: Serialize finance state, then lock money accounts in the Ledger's stable order.
    BookState state = repo.load(user, true);
    String hash = digest(action + json.writeValueAsString(c));
    var prior = repo.receipt(user, c.commandKey());
    if (prior.isPresent()) {
      if (!prior.get().hash().equals(hash))
        throw new ConflictException("FINANCE_IDEMPOTENCY_CONFLICT");
      return prior.get();
    }
    version(c, state);
    accounts.lockAccountsForUpdate(
        user, accounts.findByUserId(user).stream().map(WalletAccount::id).toList());
    var facts = repo.facts(user);
    if (PREVIEW_REQUIRED.contains(action)
        && !Objects.equals(c.revision(), token(user, action, c, state, facts)))
      throw new ConflictException("FINANCE_PREVIEW_EXPIRED");
    UUID op = ids.generate(), target = c.targetId();
    var txIds = new ArrayList<UUID>();
    Fact before = null;
    FinanceBook book = state.book();
    // Step 2: Only this trusted scope may mutate Ledger rows belonging to finance workflows.
    try (FinanceWriteScope ignored = FinanceWriteScope.enter()) {
      switch (action) {
        case "create_loan" -> target = createLoan(user, book, c, op, txIds);
        case "pay_loan" -> payLoan(user, book, c, op, txIds);
        case "archive_loan" -> {
          Loan l = loan(book, target);
          if (l.outstanding().signum() != 0) throw new ConflictException("LOAN_NOT_SETTLED");
          replaceLoan(
              book,
              new Loan(
                  l.id(),
                  l.counterparty(),
                  l.direction(),
                  l.currency(),
                  l.openedOn(),
                  l.dueDate(),
                  l.openingPrincipal(),
                  l.events(),
                  true));
        }
        case "activate_card" -> {
          activateCard(user, book, c, facts);
          target = c.accountId();
        }
        case "configure_card" -> {
          Card card = card(book, target);
          FinanceRules.closingDate(today(), requiredDay(c.closingDay()));
          FinanceRules.dueDate(today(), requiredDay(c.dueDay()));
          replaceCard(
              book,
              new Card(
                  card.accountId(),
                  c.closingDay(),
                  c.dueDay(),
                  card.trackingFrom(),
                  card.carriedDebt(),
                  card.initialCredit(),
                  card.baselineRevision(),
                  card.statements(),
                  card.payments()));
        }
        case "rebase_card" -> rebaseCard(user, book, c, facts);
        case "close_statement" -> closeStatement(user, book, c, facts);
        case "reopen_statement" -> reopen(book, c);
        case "pay_card" -> payCard(user, book, c, op, txIds);
        case "reconcile" -> {
          reconcile(user, book, c, op, txIds, facts);
          target = op;
        }
        case "transfer" -> {
          requireMoneyAccount(active(user, c.accountId()), book);
          requireMoneyAccount(active(user, c.toAccountId()), book);
          txIds.add(transfer(user, c.accountId(), c.toAccountId(), c.amount(), date(c), c.note()));
        }
        case "convert" -> {
          before = convertible(user, c, facts);
          convert(user, book, c, op, txIds, before);
        }
        case "reverse" -> reverse(user, book, c, txIds);
        default -> throw new IllegalArgumentException("Unsupported finance action");
      }
      // Step 3: Persist one receipt and protected links only after all money validation succeeded.
      repo.flush();
      repo.save(user, state.version(), book);
      Receipt receipt =
          new Receipt(
              op,
              c.commandKey(),
              hash,
              action,
              target,
              state.version() + 1,
              List.copyOf(txIds),
              before,
              now());
      repo.receipt(user, receipt);
      boolean restoredConversion =
          "reverse".equals(action)
              && repo.operation(user, c.targetId()).map(r -> r.before() != null).orElse(false);
      for (UUID tx : txIds) {
        if (restoredConversion) repo.unlink(user, tx);
        else repo.link(user, op, tx);
      }
      return receipt;
    }
  }

  /** Derives confirmation effects from current Ledger facts; it never persists a simulated row. */
  private List<PreviewEffect> previewEffects(
      UUID user,
      String action,
      FinanceCommand c,
      FinanceBook book,
      List<Fact> facts,
      BigDecimal posted) {
    Map<UUID, BigDecimal> changes = new LinkedHashMap<>();
    List<PreviewEffect> obligations = new ArrayList<>();
    BigDecimal amount = c.amount() == null ? ZERO : c.amount(),
        extra = c.fee() == null ? ZERO : c.fee();
    switch (action) {
      case "create_loan" -> {
        if (!Boolean.TRUE.equals(c.openingOnly()))
          changes.put(c.accountId(), "borrow".equals(c.direction()) ? amount : amount.negate());
        obligations.add(
            new PreviewEffect(
                null, c.counterparty(), c.currency(), "principal", ZERO, amount, amount));
      }
      case "pay_loan" -> {
        Loan l = loan(book, c.targetId());
        FinanceRules.money(amount, l.currency(), false);
        BigDecimal after = FinanceRules.afterRepayment(l.outstanding(), amount);
        changes.put(
            c.accountId(),
            "borrow".equals(l.direction()) ? amount.add(extra).negate() : amount.add(extra));
        obligations.add(
            new PreviewEffect(
                null,
                l.counterparty(),
                l.currency(),
                "principal",
                l.outstanding(),
                amount.negate(),
                after));
      }
      case "pay_card" -> {
        changes.put(c.accountId(), amount.add(extra).negate());
        changes.merge(card(book, c.targetId()).accountId(), amount, BigDecimal::add);
      }
      case "reconcile" -> changes.put(c.accountId(), amount.subtract(posted));
      case "transfer" -> {
        changes.put(c.accountId(), amount.negate());
        changes.merge(c.toAccountId(), amount, BigDecimal::add);
      }
      case "activate_card" -> changes.put(c.accountId(), ZERO);
      case "rebase_card" -> {
        Card old = card(book, c.targetId());
        WalletAccount a = active(user, old.accountId());
        BigDecimal carry = cardBaselineBalance(a, facts, old.trackingFrom(), old.payments());
        rebaseCard(user, book, c, facts);
        obligations.add(
            new PreviewEffect(
                null,
                a.name(),
                a.currency().code(),
                "principal",
                old.carriedDebt(),
                carry.negate().max(ZERO).subtract(old.carriedDebt()),
                carry.negate().max(ZERO)));
        obligations.add(
            new PreviewEffect(
                null,
                a.name(),
                a.currency().code(),
                "credit",
                old.initialCredit(),
                carry.max(ZERO).subtract(old.initialCredit()),
                carry.max(ZERO)));
      }
      case "reopen_statement", "close_statement" -> {
        Card card = card(book, c.targetId());
        CardView before = cardView(user, card, facts);
        if ("reopen_statement".equals(action)) reopen(book, c);
        else closeStatement(user, book, c, facts);
        CardView after = cardView(user, card(book, c.targetId()), facts);
        for (StatementView statement : after.statements()) {
          BigDecimal prior =
              before.statements().stream()
                  .filter(st -> st.id().equals(statement.id()))
                  .map(StatementView::remaining)
                  .findFirst()
                  .orElse(ZERO);
          obligations.add(
              new PreviewEffect(
                  null,
                  after.name() + " · " + statement.to(),
                  after.currency(),
                  "statement",
                  prior,
                  statement.remaining().subtract(prior),
                  statement.remaining()));
        }
      }

      case "convert" -> {
        Fact f = convertible(user, c, facts);
        switch (c.kind() == null ? "" : c.kind()) {
          case "card_payment" -> changes.put(card(book, c.targetId()).accountId(), f.amount());
          case "transfer" ->
              changes.put(
                  c.toAccountId(), "income".equals(f.type()) ? f.amount().negate() : f.amount());
          case "loan_draw", "loan_repay" -> {
            Loan l = loan(book, c.targetId());
            BigDecimal delta = "loan_draw".equals(c.kind()) ? f.amount() : f.amount().negate();
            obligations.add(
                new PreviewEffect(
                    null,
                    l.counterparty(),
                    l.currency(),
                    "principal",
                    l.outstanding(),
                    delta,
                    l.outstanding().add(delta)));
          }
          case "adjustment" -> changes.put(f.accountId(), ZERO);
          default -> throw new IllegalArgumentException("Conversion kind required");
        }
      }
      case "reverse" -> {
        Receipt r =
            repo.operation(user, c.targetId())
                .orElseThrow(() -> new NotFoundException("Operation not found"));
        for (UUID tx : r.transactionIds()) {
          Fact f =
              facts.stream()
                  .filter(x -> x.id().equals(tx))
                  .findFirst()
                  .orElseThrow(() -> new ConflictException("FINANCE_TRANSACTION_MISSING"));
          addReverse(changes, f);
        }
        if (r.before() != null) {
          Fact f = r.before();
          Map<UUID, BigDecimal> before = new LinkedHashMap<>();
          addReverse(before, f);
          before.forEach((id, delta) -> changes.merge(id, delta.negate(), BigDecimal::add));
        }
        for (Loan l : book.loans())
          for (LoanEvent e : l.events())
            if (e.operationId().equals(r.id()) && !e.reversed()) {
              BigDecimal delta = "draw".equals(e.kind()) ? e.principal().negate() : e.principal();
              obligations.add(
                  new PreviewEffect(
                      null,
                      l.counterparty(),
                      l.currency(),
                      "principal",
                      l.outstanding(),
                      delta,
                      l.outstanding().add(delta)));
            }
        if ("create_loan".equals(r.action()))
          for (Loan l : book.loans())
            if (l.id().equals(r.targetId()) && l.events().isEmpty())
              obligations.add(
                  new PreviewEffect(
                      null,
                      l.counterparty(),
                      l.currency(),
                      "principal",
                      l.outstanding(),
                      l.outstanding().negate(),
                      ZERO));
      }
      default -> {}
    }
    List<PreviewEffect> result = new ArrayList<>();
    changes.forEach(
        (id, delta) -> {
          WalletAccount a = active(user, id);
          result.add(
              new PreviewEffect(
                  id,
                  a.name(),
                  a.currency().code(),
                  "wallet",
                  a.currentBalance(),
                  delta,
                  a.currentBalance().add(delta)));
        });
    result.addAll(obligations);
    return result;
  }

  /** Reverses a persisted fact's exact account effects for a conversion/undo preview. */
  private void addReverse(Map<UUID, BigDecimal> changes, Fact f) {
    BigDecimal delta =
        Set.of("expense", "transfer", "loan_lending", "loan_repayment").contains(f.type())
            ? f.amount()
            : f.amount().negate();
    changes.merge(f.accountId(), delta, BigDecimal::add);
    if (f.toAccountId() != null)
      changes.merge(f.toAccountId(), f.amount().negate(), BigDecimal::add);
  }

  /**
   * Creates a principal contract, optionally recording new cash rather than an opening obligation.
   */
  private UUID createLoan(UUID user, FinanceBook book, FinanceCommand c, UUID op, List<UUID> txs) {
    // Step 1: Validate the contract independently of any cash wallet.
    if (!Set.of("borrow", "lend").contains(c.direction() == null ? "" : c.direction()))
      throw new IllegalArgumentException("Loan direction required");
    String name = requiredText(c.counterparty(), 120);
    String currency = requiredText(c.currency(), 3);
    boolean existing = Boolean.TRUE.equals(c.openingOnly());
    BigDecimal principal = FinanceRules.money(c.amount(), currency, existing);
    if (principal.signum() < 0)
      throw new IllegalArgumentException("Opening principal cannot be negative");
    LocalDate opened = date(c);
    if (c.dueDate() != null && c.dueDate().isBefore(opened))
      throw new IllegalArgumentException("Due date precedes loan opening");
    UUID id = op;
    var history = new ArrayList<LoanEvent>();
    boolean opening = Boolean.TRUE.equals(c.openingOnly());
    // Step 2: Record a disbursement only when this is new cash.
    if (!opening) {
      WalletAccount a = active(user, c.accountId());
      requireMoneyAccount(a, book);
      sameCurrency(a, currency);
      UUID tx =
          financial(
              user,
              a,
              "borrow".equals(c.direction())
                  ? TransactionType.LOAN_DRAWDOWN
                  : TransactionType.LOAN_LENDING,
              principal,
              opened,
              c.note());
      txs.add(tx);
      history.add(new LoanEvent(op, "draw", principal, tx, opened, false));
    }
    // Step 3: Persist the obligation separately from earned income and consumption.
    book.loans()
        .add(
            new Loan(
                id,
                name,
                c.direction(),
                currency,
                opened,
                c.dueDate(),
                opening ? principal : ZERO,
                history,
                false));
    return id;
  }

  /**
   * Reduces one obligation and records principal separately from fee or interest income/expense.
   */
  private void payLoan(UUID user, FinanceBook book, FinanceCommand c, UUID op, List<UUID> txs) {
    Loan l = loan(book, c.targetId());
    if (l.archived()) throw new ConflictException("LOAN_ARCHIVED");
    BigDecimal amount = FinanceRules.money(c.amount(), l.currency(), false);
    FinanceRules.afterRepayment(l.outstanding(), amount);
    if (date(c).isBefore(l.openedOn()))
      throw new IllegalArgumentException("Payment precedes loan opening");
    WalletAccount a = active(user, c.accountId());
    requireMoneyAccount(a, book);
    sameCurrency(a, l.currency());
    UUID tx =
        financial(
            user,
            a,
            "borrow".equals(l.direction())
                ? TransactionType.LOAN_REPAYMENT
                : TransactionType.LOAN_COLLECTION,
            amount,
            date(c),
            c.note());
    txs.add(tx);
    l.events().add(new LoanEvent(op, "repay", amount, tx, date(c), false));
    validateLoan(l);
    fee(user, a, c, "lend".equals(l.direction()), txs);
  }

  /** Captures the pre-tracking position once, without creating another cash movement. */
  private void activateCard(UUID user, FinanceBook book, FinanceCommand c, List<Fact> facts) {
    WalletAccount a = active(user, c.accountId());
    if (book.cards().stream().anyMatch(x -> x.accountId().equals(a.id())))
      throw new ConflictException("CARD_ALREADY_CONFIGURED");
    int closing = requiredDay(c.closingDay()), due = requiredDay(c.dueDay());
    FinanceRules.closingDate(today(), closing);
    FinanceRules.dueDate(today(), due);
    if (a.provider() != null && !a.provider().supports(AccountType.CARD, a.currency()))
      throw new IllegalArgumentException("Provider cannot represent a credit card");
    if (a.type() != AccountType.CARD)
      accounts.save(
          a.withMetadata(
              a.name(), AccountType.CARD, a.currency(), a.icon(), a.color(), now(), a.provider()));
    BigDecimal carry = cardBaselineBalance(a, facts, today(), List.of());
    book.cards()
        .add(
            new Card(
                a.id(),
                closing,
                due,
                today(),
                carry.negate().max(ZERO),
                carry.max(ZERO),
                cardBaselineRevision(a, facts, today(), List.of()),
                List.of(),
                List.of()));
  }

  /** Reconciles a changed historical carry only after the affected first statement is reopened. */
  private void rebaseCard(UUID user, FinanceBook book, FinanceCommand c, List<Fact> facts) {
    Card old = card(book, c.targetId());
    WalletAccount a = active(user, old.accountId());
    if (old.statements().stream()
        .anyMatch(st -> st.from().equals(old.trackingFrom()) && !st.open()))
      throw new ConflictException("STATEMENT_REOPEN_REQUIRED");
    BigDecimal carry = cardBaselineBalance(a, facts, old.trackingFrom(), old.payments());
    replaceCard(
        book,
        new Card(
            old.accountId(),
            old.closingDay(),
            old.dueDay(),
            old.trackingFrom(),
            carry.negate().max(ZERO),
            carry.max(ZERO),
            cardBaselineRevision(a, facts, old.trackingFrom(), old.payments()),
            old.statements(),
            old.payments()));
  }

  /** Includes old same-day transfers/adjustments while excluding tracked repayments and charges. */
  private List<Fact> cardBaselineFacts(
      WalletAccount account, List<Fact> facts, LocalDate trackingFrom, List<CardPayment> payments) {
    Set<UUID> tracked =
        payments.stream()
            .map(CardPayment::transactionId)
            .collect(java.util.stream.Collectors.toSet());
    return facts.stream()
        .filter(
            f ->
                (account.id().equals(f.accountId()) || account.id().equals(f.toAccountId()))
                    && (f.date().isBefore(trackingFrom)
                        || (f.date().equals(trackingFrom)
                            && !Set.of("income", "expense").contains(f.type())
                            && !tracked.contains(f.id()))))
        .toList();
  }

  /** Captures every non-charge legacy effect without counting accepted finance payments twice. */
  private BigDecimal cardBaselineBalance(
      WalletAccount account, List<Fact> facts, LocalDate trackingFrom, List<CardPayment> payments) {
    return account
        .startingBalance()
        .add(
            effectTotal(
                account.id(),
                cardBaselineFacts(account, facts, trackingFrom, payments).stream()
                    .filter(f -> "posted".equals(f.postingStatus()))
                    .toList()));
  }

  /** Includes baseline, currency and untracked historical facts in the carry fingerprint. */
  private String cardBaselineRevision(
      WalletAccount account, List<Fact> facts, LocalDate trackingFrom, List<CardPayment> payments) {
    return digest(
        account.startingBalance().toPlainString()
            + account.currency()
            + json.writeValueAsString(cardBaselineFacts(account, facts, trackingFrom, payments)));
  }

  /** Freezes posted charge membership for one clamped cycle without carrying unpaid debt twice. */
  private void closeStatement(UUID user, FinanceBook book, FinanceCommand c, List<Fact> facts) {
    // Step 1: Resolve the next cycle or the exact historical period reopened by the caller.
    Card card = card(book, c.targetId());
    active(user, card.accountId());
    Statement reopened =
        c.transactionId() == null
            ? null
            : card.statements().stream()
                .filter(s -> s.id().equals(c.transactionId()) && s.open())
                .findFirst()
                .orElseThrow(() -> new ConflictException("STATEMENT_NOT_OPEN"));
    LocalDate from =
        reopened != null
            ? reopened.from()
            : card.statements().stream()
                .map(Statement::to)
                .max(LocalDate::compareTo)
                .map(d -> d.plusDays(1))
                .orElse(card.trackingFrom());
    LocalDate to =
        reopened != null ? reopened.to() : FinanceRules.closingDate(from, card.closingDay());
    if (to.isBefore(from)) to = FinanceRules.closingDate(from.plusMonths(1), card.closingDay());
    if (to.isAfter(today())) throw new ConflictException("STATEMENT_CLOSING_DATE_NOT_REACHED");
    if (card.statements().stream().anyMatch(Statement::open) && reopened == null)
      throw new ConflictException("Close the reopened statement first");
    // Step 2: Freeze only posted income/expense members; pending and principal remain outside.
    LocalDate end = to;
    var members =
        facts.stream()
            .filter(
                f ->
                    charge(f, card.accountId())
                        && !f.date().isBefore(from)
                        && !f.date().isAfter(end))
            .toList();
    BigDecimal charges =
        members.stream()
            .map(f -> "expense".equals(f.type()) ? f.amount() : f.amount().negate())
            .reduce(ZERO, BigDecimal::add);
    if (from.equals(card.trackingFrom())) charges = charges.add(card.carriedDebt());
    // Step 3: Include historical carry exactly once and retain an existing contractual due date.
    Statement result =
        new Statement(
            reopened == null ? ids.generate() : reopened.id(),
            from,
            to,
            reopened == null ? FinanceRules.dueDate(to, card.dueDay()) : reopened.dueDate(),
            charges,
            members.stream().map(Fact::id).toList(),
            rangeRevision(card.accountId(), facts, from, to, true),
            false);
    if (reopened != null) card.statements().remove(reopened);
    card.statements().add(result);
  }

  /** Unlocks a specific historical period while preserving its contractual due date. */
  private void reopen(FinanceBook book, FinanceCommand c) {
    Card card = card(book, c.targetId());
    Statement s =
        card.statements().stream()
            .filter(x -> x.id().equals(c.transactionId()))
            .findFirst()
            .orElseThrow(() -> new NotFoundException("Statement not found"));
    card.statements().remove(s);
    card.statements()
        .add(
            new Statement(
                s.id(),
                s.from(),
                s.to(),
                s.dueDate(),
                s.charges(),
                s.transactionIds(),
                s.revision(),
                true));
  }

  /** Moves principal from a money account into credit, with separately categorized fees. */
  private void payCard(UUID user, FinanceBook book, FinanceCommand c, UUID op, List<UUID> txs) {
    Card card = card(book, c.targetId());
    WalletAccount from = active(user, c.accountId());
    requireMoneyAccount(from, book);
    WalletAccount to = active(user, card.accountId());
    sameCurrency(from, to.currency().code());
    if (date(c).isBefore(card.trackingFrom()))
      throw new IllegalArgumentException("Card payment precedes profile activation");
    BigDecimal amount = FinanceRules.money(c.amount(), to.currency().code(), false);
    UUID tx = transfer(user, from.id(), to.id(), amount, date(c), c.note());
    txs.add(tx);
    card.payments().add(new CardPayment(op, amount, tx, date(c), false));
    fee(user, from, c, false, txs);
  }

  /**
   * Stores an actual posted-balance observation and only its signed discrepancy as an adjustment.
   */
  private void reconcile(
      UUID user, FinanceBook book, FinanceCommand c, UUID op, List<UUID> txs, List<Fact> facts) {
    WalletAccount a = active(user, c.accountId());
    requireMoneyAccount(a, book);
    BigDecimal actual = FinanceRules.money(c.amount(), a.currency().code(), true),
        expected = posted(a, facts, today());
    BigDecimal delta = FinanceRules.reconciliationDelta(expected, actual);
    UUID adjustment = null;
    if (delta.signum() != 0) {
      requiredText(c.note(), 500);
      adjustment = financial(user, a, TransactionType.ADJUSTMENT, delta, today(), c.note());
      txs.add(adjustment);
    }
    repo.flush();
    var after = repo.facts(user);
    book.reconciliations()
        .add(
            new Reconciliation(
                op,
                a.id(),
                today(),
                now(),
                expected,
                actual,
                delta,
                c.note(),
                adjustment,
                accountRevision(accounts.requireOwned(user, a.id()), after),
                false));
  }

  /** Requires an owned, posted, unlocked regular row outside closed statement membership. */
  private Fact convertible(UUID user, FinanceCommand c, List<Fact> facts) {
    Fact f =
        facts.stream()
            .filter(x -> x.id().equals(c.transactionId()))
            .findFirst()
            .orElseThrow(() -> new NotFoundException("Transaction not found"));
    if (f.sourceLocked()
        || repo.linked(user, f.id())
        || !"regular".equals(f.originKind())
        || !Set.of("income", "expense").contains(f.type())
        || !"posted".equals(f.postingStatus()))
      throw new ConflictException("TRANSACTION_REQUIRES_SOURCE_UNLOCK_OR_IS_ALREADY_LINKED");
    requireOpenStatement(repo.load(user, false).book(), f);
    active(user, f.accountId());
    return f;
  }

  /** Frozen membership can only be changed after the affected statement is explicitly reopened. */
  private void requireOpenStatement(FinanceBook book, Fact fact) {
    for (Card card : book.cards())
      for (Statement statement : card.statements()) {
        if (!statement.open()
            && (statement.transactionIds().contains(fact.id())
                || (card.accountId().equals(fact.accountId())
                    && !fact.date().isBefore(statement.from())
                    && !fact.date().isAfter(statement.to()))))
          throw new ConflictException("STATEMENT_REOPEN_REQUIRED");
      }
  }

  /** Reinterprets an existing row in place while keeping its identity and provenance reversible. */
  private void convert(
      UUID user, FinanceBook book, FinanceCommand c, UUID op, List<UUID> txs, Fact before) {
    TransactionType type;
    UUID to = null;
    BigDecimal amount = before.amount();
    LocalDate day = before.date();
    switch (requiredText(c.kind(), 40)) {
      case "card_payment" -> {
        Card card = card(book, c.targetId());
        if (day.isBefore(card.trackingFrom()))
          throw new ConflictException("CARD_PAYMENT_PRECEDES_TRACKING");
        if (!"expense".equals(before.type()))
          throw new IllegalArgumentException("Card principal payment must be an expense");
        requireMoneyAccount(active(user, before.accountId()), book);
        to = card.accountId();
        type = TransactionType.TRANSFER;
        card.payments().add(new CardPayment(op, amount, before.id(), day, false));
      }
      case "transfer" -> {
        UUID other = c.toAccountId();
        active(user, other);
        UUID source = "income".equals(before.type()) ? other : before.accountId();
        to = "income".equals(before.type()) ? before.accountId() : other;
        requireMoneyAccount(active(user, source), book);
        requireMoneyAccount(active(user, to), book);
        rewrite(user, before, source, to, TransactionType.TRANSFER, amount);
        txs.add(before.id());
        return;
      }
      case "adjustment" -> {
        requireMoneyAccount(active(user, before.accountId()), book);
        requiredText(c.note(), 500);
        type = TransactionType.ADJUSTMENT;
        if ("expense".equals(before.type())) amount = amount.negate();
      }
      case "loan_draw", "loan_repay" -> {
        Loan l = loan(book, c.targetId());
        if (l.archived()) throw new ConflictException("LOAN_ARCHIVED");
        if (day.isBefore(l.openedOn()))
          throw new IllegalArgumentException("Transaction precedes loan opening baseline");
        boolean draw = "loan_draw".equals(c.kind()),
            incoming = draw == "borrow".equals(l.direction());
        if (incoming != "income".equals(before.type()))
          throw new IllegalArgumentException(
              "Transaction cash direction does not match this loan event");
        sameCurrency(active(user, before.accountId()), l.currency());
        requireMoneyAccount(active(user, before.accountId()), book);
        if (draw && l.openingPrincipal().signum() > 0)
          throw new ConflictException(
              "Opening principal already covers historical debt; create a zero-baseline loan for linking disbursements");
        type =
            draw
                ? (incoming ? TransactionType.LOAN_DRAWDOWN : TransactionType.LOAN_LENDING)
                : (incoming ? TransactionType.LOAN_COLLECTION : TransactionType.LOAN_REPAYMENT);
        l.events().add(new LoanEvent(op, draw ? "draw" : "repay", amount, before.id(), day, false));
        validateLoan(l);
      }
      default -> throw new IllegalArgumentException("Unsupported conversion kind");
    }
    rewrite(user, before, before.accountId(), to, type, amount);
    txs.add(before.id());
  }

  /** Undoes an accepted operation atomically and rejects invalid dependent principal histories. */
  private void reverse(UUID user, FinanceBook book, FinanceCommand c, List<UUID> txs) {
    Receipt old =
        repo.operation(user, c.targetId())
            .orElseThrow(() -> new NotFoundException("Operation not found"));
    if (book.reversedOperations().contains(old.id()))
      throw new ConflictException("OPERATION_ALREADY_REVERSED");
    if (!Set.of("create_loan", "pay_loan", "pay_card", "reconcile", "transfer", "convert")
        .contains(old.action())) throw new ConflictException("This operation cannot be reversed");
    for (Loan l : new ArrayList<>(book.loans())) {
      for (int i = 0; i < l.events().size(); i++) {
        LoanEvent e = l.events().get(i);
        if (e.operationId().equals(old.id()))
          l.events()
              .set(
                  i,
                  new LoanEvent(
                      e.operationId(), e.kind(), e.principal(), e.transactionId(), e.date(), true));
      }
      validateLoan(l);
      if ("create_loan".equals(old.action()) && l.id().equals(old.targetId())) {
        if (l.events().stream().anyMatch(e -> !e.reversed()))
          throw new ConflictException("LOAN_HAS_DEPENDENT_PAYMENTS");
        book.loans().remove(l);
      } else if (l.archived() && l.outstanding().signum() > 0)
        replaceLoan(
            book,
            new Loan(
                l.id(),
                l.counterparty(),
                l.direction(),
                l.currency(),
                l.openedOn(),
                l.dueDate(),
                l.openingPrincipal(),
                l.events(),
                false));
    }
    for (Card card : book.cards())
      for (int i = 0; i < card.payments().size(); i++) {
        CardPayment p = card.payments().get(i);
        if (p.operationId().equals(old.id()))
          card.payments()
              .set(
                  i,
                  new CardPayment(p.operationId(), p.amount(), p.transactionId(), p.date(), true));
      }
    for (int i = 0; i < book.reconciliations().size(); i++) {
      Reconciliation r = book.reconciliations().get(i);
      if (r.id().equals(old.id()))
        book.reconciliations()
            .set(
                i,
                new Reconciliation(
                    r.id(),
                    r.accountId(),
                    r.date(),
                    r.recordedAt(),
                    r.expected(),
                    r.actual(),
                    r.delta(),
                    r.reason(),
                    r.adjustmentId(),
                    r.revision(),
                    true));
    }
    if (old.before() != null) {
      Fact f = old.before();
      requireOpenStatement(book, f);
      rewrite(
          user,
          f,
          f.accountId(),
          f.toAccountId(),
          TransactionType.fromString(f.type()),
          f.amount(),
          true);
      txs.add(f.id());
    } else
      for (UUID id : old.transactionIds()) {
        Transaction t =
            transactions
                .findActive(user, id)
                .orElseThrow(() -> new ConflictException("FINANCE_TRANSACTION_MISSING"));
        active(user, t.accountId());
        if (t.toAccountId() != null) active(user, t.toAccountId());
        transactions.save(t.delete(now()));
        balances.apply(t.balanceImpact().reverse(), now());
        changed(t);
        events.append(new TransactionDeletedV1(ids.generate(), t.id(), user, now()));
        txs.add(t.id());
      }
    book.reversedOperations().add(old.id());
  }

  /**
   * Creates one canonical principal or signed adjustment entry through the Ledger domain factory.
   */
  private UUID financial(
      UUID user,
      WalletAccount a,
      TransactionType type,
      BigDecimal amount,
      LocalDate date,
      String note) {
    Transaction t =
        Transaction.recordFinancialEntry(
            ids.generate(),
            user,
            a.id(),
            a.currency(),
            type,
            new Money(amount, a.currency()),
            date,
            note,
            now());
    return persist(t);
  }

  private UUID transfer(
      UUID user, UUID from, UUID to, BigDecimal amount, LocalDate date, String note) {
    WalletAccount a = active(user, from), b = active(user, to);
    sameCurrency(a, b.currency().code());
    FinanceRules.money(amount, a.currency().code(), false);
    return persist(
        Transaction.recordTransfer(
            ids.generate(),
            user,
            a.id(),
            a.currency(),
            b.id(),
            b.currency(),
            new Money(amount, a.currency()),
            date,
            note,
            PostingStatus.POSTED,
            now()));
  }

  /** Records charges or interest separately so principal never enters income/expense totals. */
  private void fee(UUID user, WalletAccount a, FinanceCommand c, boolean income, List<UUID> txs) {
    if (c.fee() == null || c.fee().signum() == 0) return;
    BigDecimal fee = FinanceRules.money(c.fee(), a.currency().code(), false);
    Category category =
        categories
            .findOwned(user, c.feeCategoryId())
            .orElseThrow(() -> new IllegalArgumentException("Fee/interest category required"));
    txs.add(
        persist(
            Transaction.recordEntry(
                ids.generate(),
                user,
                a.id(),
                category.id(),
                category.type(),
                income ? TransactionType.INCOME : TransactionType.EXPENSE,
                new Money(fee, a.currency()),
                a.currency(),
                date(c),
                null,
                c.note(),
                PostingStatus.POSTED,
                true,
                now())));
  }

  /** Persists a row and its balance/reporting effects in the same transaction. */
  private UUID persist(Transaction t) {
    transactions.save(t);
    balances.apply(t.balanceImpact(), now());
    changed(t);
    return t.id();
  }

  /**
   * Replaces one row and reverses/reapplies its cash impact without changing provenance identity.
   */
  private void rewrite(
      UUID user, Fact f, UUID accountId, UUID to, TransactionType type, BigDecimal amount) {
    rewrite(user, f, accountId, to, type, amount, false);
  }

  /**
   * Replaces one row and reverses/reapplies its cash impact without changing provenance identity.
   */
  private void rewrite(
      UUID user,
      Fact f,
      UUID accountId,
      UUID to,
      TransactionType type,
      BigDecimal amount,
      boolean restoring) {
    Transaction current =
        transactions
            .findActive(user, f.id())
            .orElseThrow(() -> new NotFoundException("Transaction not found"));
    WalletAccount a = active(user, accountId), b = to == null ? null : active(user, to);
    if (b != null) sameCurrency(a, b.currency().code());
    sameCurrency(a, f.currency());
    Category category =
        restoring && f.categoryId() != null
            ? categories
                .findOwned(user, f.categoryId())
                .orElseThrow(() -> new ConflictException("Original category no longer exists"))
            : null;
    Transaction replacement =
        Transaction.reconstitute(
            f.id(),
            user,
            a.id(),
            a.currency(),
            to,
            b == null ? null : b.currency(),
            category == null ? null : category.id(),
            category == null ? null : category.type(),
            type,
            new Money(amount, Currency.of(f.currency())),
            f.date(),
            f.counterparty(),
            f.note(),
            PostingStatus.POSTED,
            true,
            f.idempotencyKey(),
            f.createdAt(),
            now(),
            null);
    balances.apply(current.balanceImpact().reverse(), now());
    transactions.save(replacement);
    balances.apply(replacement.balanceImpact(), now());
    changed(current);
    changed(replacement);
  }

  /** Schedules monthly reporting and expense-budget refreshes within the owning transaction. */
  private void changed(Transaction t) {
    publisher.publishEvent(
        new TransactionReportRebuildEvent(t.userId(), Set.of(YearMonth.from(t.transactionDate()))));
    if (t.type() == TransactionType.EXPENSE && t.categoryId() != null)
      events.append(
          new TransactionBudgetImpactChangedV1(
              ids.generate(),
              t.id(),
              t.userId(),
              List.of(
                  new AffectedBudgetPeriodV1(
                      t.categoryId(), YearMonth.from(t.transactionDate()).toString())),
              now()));
  }

  /** Allocates effective payments and credit oldest-due-first without duplicating carried debt. */
  private CardView cardView(UUID user, Card card, List<Fact> facts) {
    WalletAccount a = accounts.requireOwned(user, card.accountId());
    BigDecimal available =
        card.initialCredit()
            .add(
                card.payments().stream()
                    .filter(p -> !p.reversed())
                    .map(CardPayment::amount)
                    .reduce(ZERO, BigDecimal::add));
    for (Statement s : card.statements())
      if (!s.open() && s.charges().signum() < 0) available = available.subtract(s.charges());
    List<StatementView> views = new ArrayList<>();
    for (Statement s :
        card.statements().stream()
            .sorted(Comparator.comparing(Statement::dueDate).thenComparing(Statement::to))
            .toList()) {
      BigDecimal due = s.charges().max(ZERO), paid = s.open() ? ZERO : available.min(due);
      if (!s.open()) available = available.subtract(paid);
      boolean stale = !s.revision().equals(rangeRevision(a.id(), facts, s.from(), s.to(), true));
      views.add(
          new StatementView(
              s.id(),
              s.from(),
              s.to(),
              s.dueDate(),
              s.charges(),
              paid,
              due.subtract(paid),
              s.open(),
              stale,
              s.transactionIds()));
    }
    boolean baselineStale =
        !card.baselineRevision()
            .equals(cardBaselineRevision(a, facts, card.trackingFrom(), card.payments()));
    return new CardView(
        a.id(),
        a.name(),
        a.currency().code(),
        card.closingDay(),
        card.dueDay(),
        card.trackingFrom(),
        card.carriedDebt(),
        posted(a, facts, today()),
        a.currentBalance(),
        available,
        baselineStale,
        views,
        card.payments());
  }

  /** Rejects historical repayments that would precede sufficient effective principal. */
  private void validateLoan(Loan l) {
    BigDecimal balance = l.openingPrincipal();
    for (LoanEvent e :
        l.events().stream()
            .filter(x -> !x.reversed())
            .sorted(
                Comparator.comparing(LoanEvent::date)
                    .thenComparing(e -> "draw".equals(e.kind()) ? 0 : 1))
            .toList()) {
      balance =
          "draw".equals(e.kind()) ? balance.add(e.principal()) : balance.subtract(e.principal());
      if (balance.signum() < 0) throw new ConflictException("LOAN_HAS_DEPENDENT_PAYMENTS");
    }
  }

  /** Requires ownership and a usable wallet before accepting monetary side effects. */
  private WalletAccount active(UUID user, UUID id) {
    if (id == null) throw new IllegalArgumentException("Account required");
    WalletAccount a = accounts.requireOwned(user, id);
    if (a.isArchived()) throw new AccountArchivedException(id);
    return a;
  }

  /** Excludes credit liabilities from cash funding, transfers and reconciliation. */
  private void requireMoneyAccount(WalletAccount a, FinanceBook book) {
    if (a == null
        || a.type() == AccountType.CARD
        || book.cards().stream().anyMatch(c -> c.accountId().equals(a.id())))
      throw new IllegalArgumentException("Select a cash, bank or wallet account");
  }

  /** Rejects cross-currency movements until explicit FX accounting is supported. */
  private void sameCurrency(WalletAccount a, String currency) {
    if (!a.currency().code().equals(currency))
      throw new IllegalArgumentException("Account currency mismatch");
  }

  /** Resolves an obligation only inside the current owner book. */
  private Loan loan(FinanceBook book, UUID id) {
    return book.loans().stream()
        .filter(l -> l.id().equals(id))
        .findFirst()
        .orElseThrow(() -> new NotFoundException("Loan not found"));
  }

  /** Resolves a configured liability only inside the current owner book. */
  private Card card(FinanceBook book, UUID id) {
    return book.cards().stream()
        .filter(c -> c.accountId().equals(id))
        .findFirst()
        .orElseThrow(() -> new NotFoundException("Credit profile not found"));
  }

  /** Replaces one immutable loan record while retaining the book identity. */
  private void replaceLoan(FinanceBook book, Loan l) {
    book.loans().removeIf(x -> x.id().equals(l.id()));
    book.loans().add(l);
  }

  /** Replaces one credit profile while retaining its account identity. */
  private void replaceCard(FinanceBook book, Card c) {
    book.cards().removeIf(x -> x.accountId().equals(c.accountId()));
    book.cards().add(c);
  }

  /** Derives the posted position through the cutoff, independently of pending and future money. */
  private BigDecimal posted(WalletAccount a, List<Fact> facts, LocalDate until) {
    return a.startingBalance()
        .add(
            effectTotal(
                a.id(),
                facts.stream()
                    .filter(f -> "posted".equals(f.postingStatus()) && !f.date().isAfter(until))
                    .toList()));
  }

  /** Sums canonical signed ledger effects, including both sides of transfers. */
  private BigDecimal effectTotal(UUID account, List<Fact> facts) {
    BigDecimal sum = ZERO;
    for (Fact f : facts) {
      if (account.equals(f.accountId()))
        sum =
            sum.add(
                switch (f.type()) {
                  case "income",
                      "opening_balance",
                      "adjustment",
                      "loan_drawdown",
                      "loan_collection" ->
                      f.amount();
                  case "expense", "transfer", "loan_lending", "loan_repayment" ->
                      f.amount().negate();
                  default -> throw new IllegalStateException("Unsupported stored transaction type");
                });
      if (account.equals(f.toAccountId())) sum = sum.add(f.amount());
    }
    return sum;
  }

  /** Restricts statement spending to posted ordinary income and expense rows. */
  private boolean charge(Fact f, UUID account) {
    return account.equals(f.accountId())
        && "posted".equals(f.postingStatus())
        && Set.of("income", "expense").contains(f.type());
  }

  /** Fingerprints relevant ordered facts so stale previews and statements are detectable. */
  private String rangeRevision(
      UUID account, List<Fact> facts, LocalDate from, LocalDate to, boolean chargesOnly) {
    return digest(
        json.writeValueAsString(
            facts.stream()
                .filter(
                    f ->
                        (account.equals(f.accountId()) || account.equals(f.toAccountId()))
                            && !f.date().isBefore(from)
                            && !f.date().isAfter(to)
                            && (!chargesOnly || charge(f, account)))
                .toList()));
  }

  /** Includes baseline and currency in the reconciliation fingerprint. */
  private String accountRevision(WalletAccount a, List<Fact> facts) {
    return digest(
        a.startingBalance().toPlainString()
            + a.currency()
            + rangeRevision(a.id(), facts, LocalDate.MIN, LocalDate.MAX, false));
  }

  private String token(
      UUID user, String action, FinanceCommand c, BookState state, List<Fact> facts) {
    ObjectNode tree = (ObjectNode) json.valueToTree(c);
    tree.remove("revision");
    return digest(
        user
            + action
            + state.version()
            + json.writeValueAsString(tree)
            + json.writeValueAsString(
                accounts.findByUserId(user).stream()
                    .sorted(Comparator.comparing(WalletAccount::id))
                    .toList())
            + json.writeValueAsString(facts));
  }

  /** Rejects unsupported requests, excessive text, future movements and negative fees. */
  private void validate(String action, FinanceCommand c) {
    if (!ACTIONS.contains(action) || c == null)
      throw new IllegalArgumentException("Unsupported finance action");
    requiredText(c.commandKey(), 120);
    if (c.note() != null && c.note().length() > 500)
      throw new IllegalArgumentException("Note exceeds 500 characters");
    if (c.date() != null && c.date().isAfter(today()))
      throw new IllegalArgumentException("Financial movement date cannot be in the future");
    if (c.fee() != null && c.fee().signum() < 0)
      throw new IllegalArgumentException("Fee cannot be negative");
  }

  /** Requires the book revision observed by the caller before any mutable operation. */
  private void version(FinanceCommand c, BookState state) {
    if (c.expectedVersion() == null || c.expectedVersion() != state.version())
      throw new ConflictException("FINANCE_VERSION_CONFLICT");
  }

  /** Requires bounded nonblank user text and normalizes surrounding whitespace. */
  private String requiredText(String text, int max) {
    if (text == null || text.isBlank() || text.length() > max)
      throw new IllegalArgumentException("Required text is missing or too long");
    return text.trim();
  }

  /** Accepts contractual calendar days; month-end clamping happens separately. */
  private int requiredDay(Integer day) {
    if (day == null || day < 1 || day > 31)
      throw new IllegalArgumentException("Day must be between 1 and 31");
    return day;
  }

  private LocalDate today() {
    return LocalDate.now(clock);
  }

  private LocalDate date(FinanceCommand c) {
    return c.date() == null ? today() : c.date();
  }

  private OffsetDateTime now() {
    return OffsetDateTime.now(clock);
  }

  /** Computes a deterministic SHA-256 fingerprint without storing sensitive preview payloads. */
  private String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Live user-facing financial summary; wallet balances are never duplicated as obligations. */
  public record Summary(
      long version,
      List<LoanView> loans,
      List<CardView> cards,
      List<ReconciliationView> reconciliations,
      List<UUID> reversedOperations,
      List<OperationView> operations) {}

  /** Minimal audit history enabling explicit reversal after a page reload. */
  public record OperationView(
      UUID id,
      String action,
      OffsetDateTime createdAt,
      List<UUID> transactionIds,
      boolean reversible) {}

  /** Loan projection with derived outstanding principal. */
  public record LoanView(
      UUID id,
      String counterparty,
      String direction,
      String currency,
      LocalDate openedOn,
      LocalDate dueDate,
      BigDecimal openingPrincipal,
      BigDecimal outstanding,
      boolean archived,
      List<LoanEvent> events) {}

  /** Credit projection with explicit book/posted positions and deterministic remaining credit. */
  public record CardView(
      UUID accountId,
      String name,
      String currency,
      int closingDay,
      int dueDay,
      LocalDate trackingFrom,
      BigDecimal carriedDebt,
      BigDecimal postedBalance,
      BigDecimal bookBalance,
      BigDecimal unallocatedCredit,
      boolean baselineStale,
      List<StatementView> statements,
      List<CardPayment> payments) {}

  /** Statement due/paid values derived without copying debt into later periods. */
  public record StatementView(
      UUID id,
      LocalDate from,
      LocalDate to,
      LocalDate dueDate,
      BigDecimal charges,
      BigDecimal paid,
      BigDecimal remaining,
      boolean open,
      boolean stale,
      List<UUID> transactionIds) {}

  /** Checkpoint with a fingerprint-based stale flag. */
  public record ReconciliationView(Reconciliation checkpoint, boolean stale) {}

  /** Preview binds all relevant ledger/account facts to the eventual confirmation. */
  public record Preview(
      long version,
      String revision,
      UUID accountId,
      BigDecimal expectedBalance,
      BigDecimal actualBalance,
      BigDecimal delta,
      BigDecimal bookBalance,
      BigDecimal pendingBalance,
      BigDecimal futureBalance,
      List<PreviewEffect> effects) {}

  /** A wallet or obligation position shown before a monetary confirmation. */
  public record PreviewEffect(
      UUID accountId,
      String name,
      String currency,
      String kind,
      BigDecimal beforeBalance,
      BigDecimal change,
      BigDecimal afterBalance) {}
}
