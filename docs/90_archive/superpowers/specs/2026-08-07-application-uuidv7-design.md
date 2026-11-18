# Application UUIDv7 Design

## Goal

Generate new identifiers as UUIDv7 in the application and persist them to PostgreSQL `uuid` columns without changing existing identifiers.

## Decision

The application is the sole primary ID generator. `com.github.f4b6a3.uuid.UuidCreator.getTimeOrderedEpoch()` replaces every production use of `UUID.randomUUID()` that creates a persisted identifier or an externally visible identifier. Callers receive an ID before persistence, so a single transaction can use it for relations, idempotency records, and outbox events.

PostgreSQL continues to store values in its existing `uuid` columns. UUIDv4 rows remain valid. No column type alteration or data rewrite is required.

## Persistence Contract

Entities that receive an application-generated identifier must use assigned IDs. Their JPA mapping must not declare Hibernate/JPA-generated IDs, and their persistence path must use `persist` semantics for new rows rather than treating a non-null assigned ID as an existing detached entity.

Database `DEFAULT uuid_generate_v4()` expressions are retained only as legacy fallback for direct SQL inserts. They are not used by normal application writes and are not changed until a separately verified database-native UUIDv7 capability is available.

## Scope

- Replace production `UUID.randomUUID()` generation with `UuidCreator.getTimeOrderedEpoch()`.
- Update affected persistence adapters and JPA entity mappings so application-assigned IDs insert correctly.
- Add tests that validate UUIDv7 format, monotonic timestamp ordering where applicable, and transaction creation with an assigned UUIDv7.
- Do not modify existing UUID values, column types, API field types, foreign keys, or database defaults.

## Error Handling

The generator is local and has no database or network dependency. UUID creation cannot require a fallback to UUIDv4. Persistence failures continue through the existing transaction and exception handling paths.

## Verification

Run focused unit and persistence tests, then the backend test suite, Spotless, and backend build. Verify no production `UUID.randomUUID()` calls remain outside generator implementation or explicitly documented non-persistent test fixtures.
