package kakeibo.contexts.ledger.finance.infrastructure;

import jakarta.persistence.EntityManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.finance.application.FinanceRepository;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;
import kakeibo.sharedkernel.application.ConflictException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/** PostgreSQL adapter keeping finance receipts and ledger links in the caller's transaction. */
@Repository
public class JdbcFinanceRepository implements FinanceRepository {
  private final JdbcTemplate jdbc;
  private final EntityManager em;
  private final ObjectMapper json;

  /** Shares the owning service transaction with JPA Ledger writes and JDBC finance rows. */
  public JdbcFinanceRepository(JdbcTemplate jdbc, EntityManager em, ObjectMapper json) {
    this.jdbc = jdbc;
    this.em = em;
    this.json = json;
  }

  @Override
  public BookState load(UUID user, boolean lock) {
    if (lock)
      jdbc.update("insert into finance_books(user_id) values (?) on conflict do nothing", user);
    List<BookState> rows =
        jdbc.query(
            "select version,payload::text from finance_books where user_id=?"
                + (lock ? " for update" : ""),
            (r, n) ->
                new BookState(r.getLong(1), json.readValue(r.getString(2), FinanceBook.class)),
            user);
    return rows.isEmpty() ? new BookState(0, FinanceBook.empty()) : rows.getFirst();
  }

  @Override
  public void save(UUID user, long version, FinanceBook book) {
    if (jdbc.update(
            "update finance_books set payload=cast(? as jsonb),version=version+1,updated_at=now() where user_id=? and version=?",
            json.writeValueAsString(book),
            user,
            version)
        != 1) throw new ConflictException("FINANCE_VERSION_CONFLICT");
  }

  @Override
  public List<Fact> facts(UUID user) {
    flush();
    return jdbc.query(
        """
        select t.*, exists(select 1 from transaction_source_metadata s where s.transaction_id=t.id
          and s.provider_code is not null and s.source_mode=1) as source_locked
        from transactions t where t.user_id=? and t.deleted_at is null order by t.id
        """,
        (r, n) -> fact(r),
        user);
  }

  /** Maps the canonical row and strict-source flag without exposing source payloads. */
  private Fact fact(ResultSet r) throws SQLException {
    return new Fact(
        r.getObject("id", UUID.class),
        r.getObject("account_id", UUID.class),
        r.getObject("to_account_id", UUID.class),
        r.getObject("category_id", UUID.class),
        r.getString("type").toLowerCase(java.util.Locale.ROOT),
        r.getBigDecimal("amount"),
        r.getString("currency"),
        r.getDate("txn_date").toLocalDate(),
        r.getString("note"),
        r.getString("counterparty_name"),
        r.getString("posting_status").toLowerCase(java.util.Locale.ROOT),
        r.getString("origin_kind"),
        r.getObject("created_at", OffsetDateTime.class),
        r.getObject("updated_at", OffsetDateTime.class),
        r.getLong("row_version"),
        r.getString("idempotency_key"),
        r.getBoolean("source_locked"));
  }

  @Override
  public Optional<Receipt> receipt(UUID user, String key) {
    return jdbc
        .query(
            "select receipt::text from finance_operations where user_id=? and command_key=?",
            (r, n) -> json.readValue(r.getString(1), Receipt.class),
            user,
            key)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<Receipt> operation(UUID user, UUID id) {
    return jdbc
        .query(
            "select receipt::text from finance_operations where user_id=? and id=?",
            (r, n) -> json.readValue(r.getString(1), Receipt.class),
            user,
            id)
        .stream()
        .findFirst();
  }

  @Override
  public void receipt(UUID user, Receipt receipt) {
    jdbc.update(
        "insert into finance_operations(id,user_id,command_key,request_hash,receipt) values (?,?,?,?,cast(? as jsonb))",
        receipt.id(),
        user,
        receipt.key(),
        receipt.hash(),
        json.writeValueAsString(receipt));
  }

  @Override
  public void link(UUID user, UUID operation, UUID transaction) {
    flush();
    jdbc.update(
        "insert into finance_transaction_links(transaction_id,user_id,operation_id) values (?,?,?) on conflict(transaction_id) do update set operation_id=excluded.operation_id where finance_transaction_links.user_id=excluded.user_id",
        transaction,
        user,
        operation);
  }

  @Override
  public void unlink(UUID user, UUID transaction) {
    jdbc.update(
        "delete from finance_transaction_links where user_id=? and transaction_id=?",
        user,
        transaction);
  }

  @Override
  public List<Receipt> operations(UUID user) {
    return jdbc.query(
        "select receipt::text from finance_operations where user_id=? order by created_at,id",
        (r, n) -> json.readValue(r.getString(1), Receipt.class),
        user);
  }

  @Override
  public boolean linked(UUID user, UUID transaction) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists(select 1 from finance_transaction_links where user_id=? and transaction_id=?)",
            Boolean.class,
            user,
            transaction));
  }

  @Override
  public void flush() {
    em.flush();
  }
}
