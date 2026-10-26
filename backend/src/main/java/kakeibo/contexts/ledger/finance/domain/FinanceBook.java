package kakeibo.contexts.ledger.finance.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** User-owned obligation and checkpoint state; wallet money remains owned by the Ledger. */
public record FinanceBook(
    List<Loan> loans,
    List<Card> cards,
    List<Reconciliation> reconciliations,
    List<UUID> reversedOperations) {
  /** Copies aggregate collections so command simulation cannot mutate a previously loaded book. */
  public FinanceBook {
    loans = new ArrayList<>(loans == null ? List.of() : loans);
    cards = new ArrayList<>(cards == null ? List.of() : cards);
    reconciliations = new ArrayList<>(reconciliations == null ? List.of() : reconciliations);
    reversedOperations =
        new ArrayList<>(reversedOperations == null ? List.of() : reversedOperations);
  }

  /** Creates an empty book without manufacturing financial events. */
  public static FinanceBook empty() {
    return new FinanceBook(List.of(), List.of(), List.of(), List.of());
  }

  /** Principal contract, independently identifiable from any cash wallet. */
  public record Loan(
      UUID id,
      String counterparty,
      String direction,
      String currency,
      LocalDate openedOn,
      LocalDate dueDate,
      BigDecimal openingPrincipal,
      List<LoanEvent> events,
      boolean archived) {
    /** Retains private event-list ownership for reversible command mutations. */
    public Loan {
      events = new ArrayList<>(events == null ? List.of() : events);
    }

    /** Derives principal from baseline and effective disbursements/repayments. */
    public BigDecimal outstanding() {
      BigDecimal total = openingPrincipal;
      for (LoanEvent e : events)
        if (!e.reversed()) {
          total =
              "draw".equals(e.kind()) ? total.add(e.principal()) : total.subtract(e.principal());
        }
      return total;
    }
  }

  /** A principal event tied to the same operation as its wallet transaction. */
  public record LoanEvent(
      UUID operationId,
      String kind,
      BigDecimal principal,
      UUID transactionId,
      LocalDate date,
      boolean reversed) {}

  /** Credit profile with historical carry and deterministic statement/payment allocations. */
  public record Card(
      UUID accountId,
      int closingDay,
      int dueDay,
      LocalDate trackingFrom,
      BigDecimal carriedDebt,
      BigDecimal initialCredit,
      String baselineRevision,
      List<Statement> statements,
      List<CardPayment> payments) {
    /** Keeps statement and payment collections private to the loaded aggregate. */
    public Card {
      statements = new ArrayList<>(statements == null ? List.of() : statements);
      payments = new ArrayList<>(payments == null ? List.of() : payments);
    }
  }

  /** Frozen statement membership and charges; allocations are derived from payment events. */
  public record Statement(
      UUID id,
      LocalDate from,
      LocalDate to,
      LocalDate dueDate,
      BigDecimal charges,
      List<UUID> transactionIds,
      String revision,
      boolean open) {
    /** Freezes membership at the statement boundary. */
    public Statement {
      transactionIds = List.copyOf(transactionIds);
    }
  }

  /** Actual card principal payment; excess stays as unallocated card credit. */
  public record CardPayment(
      UUID operationId, BigDecimal amount, UUID transactionId, LocalDate date, boolean reversed) {}

  /** A confirmed posted-balance observation and its optional signed adjustment. */
  public record Reconciliation(
      UUID id,
      UUID accountId,
      LocalDate date,
      OffsetDateTime recordedAt,
      BigDecimal expected,
      BigDecimal actual,
      BigDecimal delta,
      String reason,
      UUID adjustmentId,
      String revision,
      boolean reversed) {}
}
