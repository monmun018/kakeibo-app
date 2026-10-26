package kakeibo.contexts.ledger.finance.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.finance.application.FinanceRepository;
import kakeibo.contexts.ledger.finance.application.FinancialBackupPort;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Preserves financial aggregates and audit receipts through validated, owner-scoped backup restore.
 */
@Component
public class FinancialBackupAdapter implements FinancialBackupPort {
  private final FinanceRepository repo;
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private final UuidGenerator ids;

  /** Shares the caller's database transaction with core Ledger portability. */
  public FinancialBackupAdapter(
      FinanceRepository repo, JdbcTemplate jdbc, ObjectMapper json, UuidGenerator ids) {
    this.repo = repo;
    this.jdbc = jdbc;
    this.json = json;
    this.ids = ids;
  }

  @Override
  public Archive export(UUID user) {
    var operations =
        jdbc.query(
            "select receipt::text from finance_operations where user_id=? order by created_at,id",
            (r, n) -> json.readValue(r.getString(1), FinanceRepository.Receipt.class),
            user);
    var links =
        jdbc.query(
            "select l.transaction_id,l.operation_id from finance_transaction_links l join transactions t on t.id=l.transaction_id where l.user_id=? and t.deleted_at is null order by l.transaction_id",
            (r, n) -> new Link(r.getObject(1, UUID.class), r.getObject(2, UUID.class)),
            user);
    return new Archive(repo.load(user, false).book(), operations, links);
  }

  @Override
  public void clear(UUID user) {
    repo.load(user, true);
    jdbc.update("delete from finance_transaction_links where user_id=?", user);
    jdbc.update("delete from finance_operations where user_id=?", user);
    jdbc.update("delete from finance_books where user_id=?", user);
  }

  @Override
  public void validateMerge(UUID user, Archive archive) {
    repo.load(user, true);
    if (export(user).present())
      throw new ConflictException(
          "FINANCE_MERGE_CONFLICT: restore into an empty financial book or use clean restore");
  }

  @Override
  public void restore(
      UUID user,
      Archive archive,
      Map<UUID, UUID> accounts,
      Map<UUID, UUID> transactions,
      Map<UUID, UUID> categories) {
    if (!archive.present()) {
      boolean orphanPrincipal =
          repo.facts(user).stream()
              .anyMatch(
                  f ->
                      transactions.containsValue(f.id())
                          && Set.of(
                                  "loan_drawdown",
                                  "loan_lending",
                                  "loan_repayment",
                                  "loan_collection")
                              .contains(f.type()));
      if (orphanPrincipal) invalid();
      return;
    }
    validateLinks(archive, accounts, transactions);
    // Step 1: Rebase identities, including globally unique receipt ids, to the restored owner.
    Map<UUID, UUID> mapping = new HashMap<>(accounts);
    mapping.putAll(transactions);
    mapping.putAll(categories);
    for (var receipt : archive.operations()) {
      if (mapping.containsKey(receipt.id()))
        throw new IllegalArgumentException("Financial operation identity overlaps a core identity");
      mapping.put(receipt.id(), ids.generate());
    }
    for (var loan : archive.book().loans()) mapping.putIfAbsent(loan.id(), ids.generate());
    for (var card : archive.book().cards())
      for (var statement : card.statements()) mapping.putIfAbsent(statement.id(), ids.generate());
    for (var check : archive.book().reconciliations())
      mapping.putIfAbsent(check.id(), ids.generate());
    Archive rebased =
        json.treeToValue(remap(json.valueToTree(archive), mapping, ""), Archive.class);
    validateEconomics(
        user, rebased, Set.copyOf(accounts.values()), Set.copyOf(transactions.values()));
    // Step 2: Preserve observations as history, requiring a new reconciliation after restore.
    var checks =
        rebased.book().reconciliations().stream()
            .map(
                r ->
                    new FinanceBook.Reconciliation(
                        r.id(),
                        r.accountId(),
                        r.date(),
                        r.recordedAt(),
                        r.expected(),
                        r.actual(),
                        r.delta(),
                        r.reason(),
                        r.adjustmentId(),
                        "restored:" + r.revision(),
                        r.reversed()))
            .toList();
    var cards =
        rebased.book().cards().stream()
            .map(
                c ->
                    new FinanceBook.Card(
                        c.accountId(),
                        c.closingDay(),
                        c.dueDay(),
                        c.trackingFrom(),
                        c.carriedDebt(),
                        c.initialCredit(),
                        "restored:" + c.baselineRevision(),
                        c.statements(),
                        c.payments()))
            .toList();
    FinanceBook book =
        new FinanceBook(rebased.book().loans(), cards, checks, rebased.book().reversedOperations());
    var state = repo.load(user, true);
    repo.save(user, state.version(), book);
    // Step 3: Restore receipts before FK links; imported keys cannot collide with live retries.
    for (var r : rebased.operations())
      repo.receipt(
          user,
          new FinanceRepository.Receipt(
              r.id(),
              "restore:" + r.id(),
              r.hash(),
              r.action(),
              r.targetId(),
              r.version(),
              r.transactionIds(),
              r.before(),
              r.createdAt()));
    for (var link : rebased.links()) repo.link(user, link.operationId(), link.transactionId());
  }

  /** Resolves active references before generating any replacement identities. */
  private void validateLinks(
      Archive archive, Map<UUID, UUID> accounts, Map<UUID, UUID> transactions) {
    Set<UUID> receipts = new HashSet<>();
    for (var receipt : archive.operations())
      if (!receipts.add(receipt.id()))
        throw new IllegalArgumentException("Duplicate financial operation identity");
    for (var link : archive.links())
      if (!transactions.containsKey(link.transactionId()) || !receipts.contains(link.operationId()))
        throw new IllegalArgumentException(
            "Financial backup has an unresolved transaction/operation link");
    for (var l : archive.book().loans()) {
      if (l.openingPrincipal().signum() < 0 || l.outstanding().signum() < 0)
        throw new IllegalArgumentException("Invalid restored principal");
      for (var e : l.events())
        if (!e.reversed()
            && (!transactions.containsKey(e.transactionId())
                || !receipts.contains(e.operationId())))
          throw new IllegalArgumentException("Financial backup has an unresolved loan event");
    }
    for (var c : archive.book().cards()) {
      if (!accounts.containsKey(c.accountId()))
        throw new IllegalArgumentException("Financial backup has an unresolved credit account");
      for (var p : c.payments())
        if (!p.reversed()
            && (!transactions.containsKey(p.transactionId())
                || !receipts.contains(p.operationId())))
          throw new IllegalArgumentException("Financial backup has an unresolved card payment");
      for (var s : c.statements())
        if (!s.open() && s.transactionIds().stream().anyMatch(id -> !transactions.containsKey(id)))
          throw new IllegalArgumentException(
              "Financial backup has an unresolved closed statement member");
    }
    for (var r : archive.book().reconciliations())
      if (!accounts.containsKey(r.accountId())
          || (!r.reversed()
              && r.adjustmentId() != null
              && !transactions.containsKey(r.adjustmentId())))
        throw new IllegalArgumentException("Financial backup has an unresolved checkpoint");
  }

  /** Verifies economic invariants against the restored Ledger, beyond foreign-key existence. */
  private void validateEconomics(
      UUID user, Archive archive, Set<UUID> accounts, Set<UUID> transactionIds) {
    var facts =
        repo.facts(user).stream()
            .collect(java.util.stream.Collectors.toMap(FinanceRepository.Fact::id, f -> f));
    var receipts =
        archive.operations().stream()
            .collect(java.util.stream.Collectors.toMap(FinanceRepository.Receipt::id, r -> r));
    Map<UUID, UUID> links = new HashMap<>();
    for (var link : archive.links()) {
      var receipt = receipts.get(link.operationId());
      if (links.putIfAbsent(link.transactionId(), link.operationId()) != null
          || receipt == null
          || !receipt.transactionIds().contains(link.transactionId())
          || !facts.containsKey(link.transactionId())) invalid();
    }
    Set<UUID> events = new HashSet<>(),
        loans = new HashSet<>(),
        cards = new HashSet<>(),
        checks = new HashSet<>();
    for (var loan : archive.book().loans()) {
      if (!loans.add(loan.id())
          || !Set.of("borrow", "lend").contains(loan.direction())
          || loan.openedOn() == null
          || loan.counterparty() == null
          || loan.counterparty().isBlank()) invalid();
      kakeibo.contexts.ledger.finance.domain.FinanceRules.money(
          loan.openingPrincipal(), loan.currency(), true);
      if (loan.openingPrincipal().signum() < 0) invalid();
      BigDecimal balance = loan.openingPrincipal();
      for (var event :
          loan.events().stream()
              .filter(e -> !e.reversed())
              .sorted(
                  java.util.Comparator.comparing(FinanceBook.LoanEvent::date)
                      .thenComparing(e -> "draw".equals(e.kind()) ? 0 : 1))
              .toList()) {
        if (!Set.of("draw", "repay").contains(event.kind())
            || event.date().isBefore(loan.openedOn())) invalid();
        kakeibo.contexts.ledger.finance.domain.FinanceRules.money(
            event.principal(), loan.currency(), false);
        var fact =
            eventFact(facts, receipts, links, events, event.operationId(), event.transactionId());
        boolean draw = "draw".equals(event.kind()),
            incoming = draw == "borrow".equals(loan.direction());
        String type =
            draw
                ? (incoming ? "loan_drawdown" : "loan_lending")
                : (incoming ? "loan_collection" : "loan_repayment");
        if (!type.equals(fact.type())
            || fact.amount().compareTo(event.principal()) != 0
            || !loan.currency().equals(fact.currency())
            || !event.date().equals(fact.date())
            || !loan.id().equals(receipts.get(event.operationId()).targetId())) invalid();
        balance = draw ? balance.add(event.principal()) : balance.subtract(event.principal());
        if (balance.signum() < 0) invalid();
      }
      if (loan.archived() && balance.signum() != 0) invalid();
    }
    for (var card : archive.book().cards()) {
      if (!cards.add(card.accountId())
          || !accounts.contains(card.accountId())
          || card.trackingFrom() == null
          || card.carriedDebt().signum() < 0
          || card.initialCredit().signum() < 0
          || (card.carriedDebt().signum() > 0 && card.initialCredit().signum() > 0)) invalid();
      String currency =
          jdbc.queryForObject(
              "select currency from accounts where id=? and user_id=? and type='card'",
              String.class,
              card.accountId(),
              user);
      if (currency == null) invalid();
      kakeibo.contexts.ledger.finance.domain.FinanceRules.closingDate(
          card.trackingFrom(), card.closingDay());
      kakeibo.contexts.ledger.finance.domain.FinanceRules.dueDate(
          card.trackingFrom(), card.dueDay());
      for (var payment : card.payments())
        if (!payment.reversed()) {
          kakeibo.contexts.ledger.finance.domain.FinanceRules.money(
              payment.amount(), currency, false);
          var fact =
              eventFact(
                  facts, receipts, links, events, payment.operationId(), payment.transactionId());
          if (!"transfer".equals(fact.type())
              || !card.accountId().equals(fact.toAccountId())
              || fact.amount().compareTo(payment.amount()) != 0
              || !currency.equals(fact.currency())
              || !payment.date().equals(fact.date())
              || payment.date().isBefore(card.trackingFrom())) invalid();
        }
      Set<UUID> statementIds = new HashSet<>();
      LocalDate previous = null;
      for (var statement :
          card.statements().stream()
              .sorted(java.util.Comparator.comparing(FinanceBook.Statement::from))
              .toList()) {
        if (!statementIds.add(statement.id())
            || statement.from().isAfter(statement.to())
            || !statement.dueDate().isAfter(statement.to())
            || (previous != null && !statement.from().isAfter(previous))) invalid();
        previous = statement.to();
        if (!statement.open()) {
          var members =
              facts.values().stream()
                  .filter(
                      f ->
                          card.accountId().equals(f.accountId())
                              && "posted".equals(f.postingStatus())
                              && Set.of("income", "expense").contains(f.type())
                              && !f.date().isBefore(statement.from())
                              && !f.date().isAfter(statement.to()))
                  .toList();
          Set<UUID> ids =
              members.stream()
                  .map(FinanceRepository.Fact::id)
                  .collect(java.util.stream.Collectors.toSet());
          if (ids.size() != statement.transactionIds().size()
              || !ids.equals(new HashSet<>(statement.transactionIds()))) invalid();
          BigDecimal charges =
              statement.from().equals(card.trackingFrom()) ? card.carriedDebt() : BigDecimal.ZERO;
          for (var fact : members)
            charges =
                charges.add("expense".equals(fact.type()) ? fact.amount() : fact.amount().negate());
          if (charges.compareTo(statement.charges()) != 0) invalid();
        }
        for (UUID id : statement.transactionIds())
          if (!statement.open()) {
            var fact = facts.get(id);
            if (fact == null
                || !card.accountId().equals(fact.accountId())
                || !Set.of("income", "expense").contains(fact.type())
                || !"posted".equals(fact.postingStatus())
                || fact.date().isBefore(statement.from())
                || fact.date().isAfter(statement.to())) invalid();
          }
      }
    }
    for (var check : archive.book().reconciliations()) {
      if (!checks.add(check.id())
          || check.actual().subtract(check.expected()).compareTo(check.delta()) != 0
          || (check.delta().signum() == 0) != (check.adjustmentId() == null)) invalid();
      if (!check.reversed() && check.adjustmentId() != null) {
        var fact = eventFact(facts, receipts, links, events, check.id(), check.adjustmentId());
        if (!"adjustment".equals(fact.type())
            || !check.accountId().equals(fact.accountId())
            || fact.amount().compareTo(check.delta()) != 0
            || !check.date().equals(fact.date())) invalid();
      }
    }
    for (UUID id : transactionIds) {
      var fact = facts.get(id);
      if (fact != null
          && Set.of("loan_drawdown", "loan_lending", "loan_repayment", "loan_collection")
              .contains(fact.type())
          && !events.contains(id)) invalid();
    }
  }

  /** Requires an active event to own the same posted row through its immutable receipt and link. */
  private FinanceRepository.Fact eventFact(
      Map<UUID, FinanceRepository.Fact> facts,
      Map<UUID, FinanceRepository.Receipt> receipts,
      Map<UUID, UUID> links,
      Set<UUID> events,
      UUID operation,
      UUID transaction) {
    var fact = facts.get(transaction);
    var receipt = receipts.get(operation);
    if (fact == null
        || receipt == null
        || !events.add(transaction)
        || !operation.equals(links.get(transaction))
        || !receipt.transactionIds().contains(transaction)
        || !"posted".equals(fact.postingStatus())
        || fact.categoryId() != null) invalid();
    return fact;
  }

  /** Rejects the complete restore transaction rather than accepting a partially consistent book. */
  private void invalid() {
    throw new IllegalArgumentException("Financial backup violates Ledger accounting invariants");
  }

  /** Rewrites only identity fields, preserving free text, source identifiers and audit hashes. */
  private JsonNode remap(JsonNode node, Map<UUID, UUID> mapping, String field) {
    if (node.isObject()) {
      ObjectNode result = json.createObjectNode();
      for (var property : node.properties())
        result.set(property.getKey(), remap(property.getValue(), mapping, property.getKey()));
      return result;
    }
    if (node.isArray()) {
      ArrayNode result = json.createArrayNode();
      for (JsonNode child : node) result.add(remap(child, mapping, field));
      return result;
    }
    if (node.isString()
        && Set.of(
                "id",
                "targetId",
                "accountId",
                "toAccountId",
                "categoryId",
                "operationId",
                "transactionId",
                "adjustmentId",
                "transactionIds",
                "reversedOperations")
            .contains(field)) {
      try {
        UUID old = UUID.fromString(node.asString());
        if (mapping.containsKey(old))
          return json.getNodeFactory().stringNode(mapping.get(old).toString());
      } catch (IllegalArgumentException ignored) {
        return node;
      }
    }
    return node;
  }
}
