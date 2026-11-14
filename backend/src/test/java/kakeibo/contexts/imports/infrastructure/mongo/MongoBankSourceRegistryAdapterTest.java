package kakeibo.contexts.imports.infrastructure.mongo;

import static org.assertj.core.api.Assertions.assertThat;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.BatchReservationResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.DuplicateCheckResult;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.SourceReservationItem;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.StaleReconciliationResult;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class MongoBankSourceRegistryAdapterTest {

    @Container
    private static final MongoDBContainer MONGO =
            new MongoDBContainer(DockerImageName.parse("mongo:7.0"));

    private static MongoClient mongoClient;
    private static MongoDatabase database;
    private MongoBankSourceRegistryAdapter adapter;

    @AfterAll
    static void afterAll() {
        if (mongoClient != null) {
            mongoClient.close();
        }
    }

    @BeforeEach
    void setUp() {
        if (mongoClient == null) {
            mongoClient = MongoClients.create(MONGO.getConnectionString());
            database = mongoClient.getDatabase("kakeibo_test");
        }
        database.drop();
        MongoIndexInitializer indexInitializer = new MongoIndexInitializer(database);
        indexInitializer.ensureIndexes();
        adapter = new MongoBankSourceRegistryAdapter(database, 300);
    }

    @Test
    void checkDuplicatesReturnsNewForUnseenDocuments() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;

        DuplicateCheckResult result =
                adapter.checkDuplicates(userId, accountId, providerCode, List.of("doc-1", "doc-2"));

        assertThat(result.documentStatus()).containsEntry("doc-1", "NEW");
        assertThat(result.documentStatus()).containsEntry("doc-2", "NEW");
    }

    @Test
    void reservesNewBatchAndHandlesRetriesAndConflicts() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner1 = "cmd-1";
        String owner2 = "cmd-2";

        SourceReservationItem item1 =
                new SourceReservationItem("doc-1", "hash-1", Map.of("summary", "デビット1"));
        SourceReservationItem item2 =
                new SourceReservationItem("doc-2", "hash-2", Map.of("summary", "給与"));

        // 1. Initial reservation by owner1
        BatchReservationResult res1 =
                adapter.reserveBatch(userId, accountId, providerCode, owner1, List.of(item1, item2));
        assertThat(res1.reserved()).containsExactlyInAnyOrder("doc-1", "doc-2");
        assertThat(res1.committedDuplicates()).isEmpty();
        assertThat(res1.busyConflicts()).isEmpty();

        // 2. Retry by SAME owner1 is accepted
        BatchReservationResult resRetry =
                adapter.reserveBatch(userId, accountId, providerCode, owner1, List.of(item1, item2));
        assertThat(resRetry.reserved()).containsExactlyInAnyOrder("doc-1", "doc-2");
        assertThat(resRetry.busyConflicts()).isEmpty();

        // 3. Attempt by DIFFERENT owner2 while lease is active is a busy conflict
        BatchReservationResult resConflict =
                adapter.reserveBatch(userId, accountId, providerCode, owner2, List.of(item1));
        assertThat(resConflict.busyConflicts()).containsExactly("doc-1");
        assertThat(resConflict.reserved()).isEmpty();

        // 4. Finalize owner1 batch to COMMITTED
        UUID txId1 = UUID.randomUUID();
        int finalized =
                adapter.finalizeBatch(owner1, Map.of("doc-1", txId1, "doc-2", UUID.randomUUID()));
        assertThat(finalized).isEqualTo(2);

        // 5. Subsequent reservation attempt sees COMMITTED duplicate
        BatchReservationResult resDup =
                adapter.reserveBatch(userId, accountId, providerCode, owner2, List.of(item1));
        assertThat(resDup.committedDuplicates()).containsExactly("doc-1");
        assertThat(resDup.reserved()).isEmpty();
    }

    @Test
    void reserveBatchThrowsIntegrityErrorWhenImmutableIdentityOrPayloadMismatchesOnRetry() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner = "cmd-1";

        SourceReservationItem itemOriginal =
                new SourceReservationItem(
                        "doc-integrity", "hash-orig", Map.of("summary", "デビット", "amount", "1000"));
        adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(itemOriginal));

        // Attempt with same docId but tampered payload
        SourceReservationItem itemTampered =
                new SourceReservationItem(
                        "doc-integrity", "hash-orig", Map.of("summary", "デビット", "amount", "99999"));
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(itemTampered)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOURCE_INTEGRITY_ERROR");

        // Attempt with same docId but wrong user
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                adapter.reserveBatch(
                                        UUID.randomUUID(), accountId, providerCode, owner, List.of(itemOriginal)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOURCE_INTEGRITY_ERROR");
    }

    @Test
    void releaseBatchSetsStatusFailed() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner = "cmd-cancel";

        SourceReservationItem item =
                new SourceReservationItem("doc-cancel", "hash-c", Map.of("summary", "キャンセル"));
        adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(item));

        adapter.releaseBatch(owner);

        MongoCollection<Document> collection = database.getCollection("bank_source_documents");
        Document doc = collection.find(new Document("_id", "doc-cancel")).first();
        assertThat(doc).isNotNull();
        assertThat(doc.getString("status")).isEqualTo("FAILED");
    }

    @Test
    void loadsCommittedSourcePayloadForReset() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner = "cmd-load";

        SourceReservationItem item =
                new SourceReservationItem(
                        "doc-load", "hash-load", Map.of("summary", "デビット", "paymentAmount", "1000"));
        adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(item));
        adapter.finalizeBatch(owner, Map.of("doc-load", UUID.randomUUID()));

        Optional<Map<String, Object>> payload =
                adapter.loadSourcePayload(userId, accountId, providerCode, "doc-load");
        assertThat(payload).isPresent();
        assertThat(payload.get()).containsEntry("summary", "デビット");
        assertThat(payload.get()).containsEntry("paymentAmount", "1000");

        // Rejects load for wrong user
        Optional<Map<String, Object>> wrongUserPayload =
                adapter.loadSourcePayload(UUID.randomUUID(), accountId, providerCode, "doc-load");
        assertThat(wrongUserPayload).isEmpty();
    }

    @Test
    void reconcilesStaleReservationsBasedOnLedgerLookup() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;

        MongoCollection<Document> collection = database.getCollection("bank_source_documents");
        Instant past = Instant.now().minus(10, ChronoUnit.MINUTES);

        // Stale doc where transaction was committed to postgres
        Document staleWithTx =
                new Document("_id", "doc-stale-committed")
                        .append("userId", userId.toString())
                        .append("accountId", accountId.toString())
                        .append("providerCode", (int) providerCode)
                        .append("status", "RESERVED")
                        .append("reservationOwner", "cmd-stale-1")
                        .append("leaseUntil", past)
                        .append("payload", new Document("summary", "test"));
        collection.insertOne(staleWithTx);

        // Stale doc where transaction was aborted / never in postgres
        Document staleNoTx =
                new Document("_id", "doc-stale-failed")
                        .append("userId", userId.toString())
                        .append("accountId", accountId.toString())
                        .append("providerCode", (int) providerCode)
                        .append("status", "RESERVED")
                        .append("reservationOwner", "cmd-stale-2")
                        .append("leaseUntil", past)
                        .append("payload", new Document("summary", "test2"));
        collection.insertOne(staleNoTx);

        UUID resolvedTxId = UUID.randomUUID();
        StaleReconciliationResult reconResult =
                adapter.reconcileStaleReservations(
                        Instant.now(),
                        docRef ->
                                "doc-stale-committed".equals(docRef)
                                        ? Optional.of(resolvedTxId)
                                        : Optional.empty());

        assertThat(reconResult.recoveredCount()).isEqualTo(1);
        assertThat(reconResult.releasedCount()).isEqualTo(1);
        assertThat(reconResult.mismatchCount()).isEqualTo(0);

        Document doc1 = collection.find(new Document("_id", "doc-stale-committed")).first();
        assertThat(doc1.getString("status")).isEqualTo("COMMITTED");
        assertThat(doc1.getString("transactionId")).isEqualTo(resolvedTxId.toString());

        Document doc2 = collection.find(new Document("_id", "doc-stale-failed")).first();
        assertThat(doc2.getString("status")).isEqualTo("FAILED");
    }

    @Test
    void doesNotReleaseReservationThatWasTakenOverDuringLedgerLookup() {
        String docId = "doc-stale-takeover";
        String originalOwner = "cmd-original";
        String newOwner = "cmd-new";
        Instant staleLease = Instant.now().minus(10, ChronoUnit.MINUTES);
        MongoCollection<Document> collection = database.getCollection("bank_source_documents");
        collection.insertOne(
                new Document("_id", docId)
                        .append("status", "RESERVED")
                        .append("reservationOwner", originalOwner)
                        .append("leaseUntil", staleLease)
                        .append("payload", new Document("summary", "test")));

        StaleReconciliationResult result =
                adapter.reconcileStaleReservations(
                        Instant.now(),
                        ignored -> {
                            Date extendedLease = Date.from(Instant.now().plus(5, ChronoUnit.MINUTES));
                            Document reassignedFields =
                                    new Document("reservationOwner", newOwner).append("leaseUntil", extendedLease);
                            collection.updateOne(
                                    new Document("_id", docId), new Document("$set", reassignedFields));
                            return Optional.empty();
                        });

        assertThat(result.recoveredCount()).isZero();
        assertThat(result.releasedCount()).isZero();
        assertThat(result.mismatchCount()).isEqualTo(1);
        Document document = collection.find(new Document("_id", docId)).first();
        assertThat(document.getString("status")).isEqualTo("RESERVED");
        assertThat(document.getString("reservationOwner")).isEqualTo(newOwner);
    }

    @Test
    void reservesBatchWithRepeatedItemsWithoutConflict() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner = "cmd-repeated";

        SourceReservationItem item1 =
                new SourceReservationItem("doc-repeat", "hash-repeat", Map.of("summary", "デビット"));
        SourceReservationItem item2 =
                new SourceReservationItem("doc-repeat", "hash-repeat", Map.of("summary", "デビット"));

        BatchReservationResult result =
                adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(item1, item2));

        assertThat(result.reserved()).containsExactly("doc-repeat");
        assertThat(result.committedDuplicates()).containsExactly("doc-repeat");
        assertThat(result.busyConflicts()).isEmpty();

        // Verify idempotent retry of the same batch with repeated items
        BatchReservationResult retryResult =
                adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(item1, item2));

        assertThat(retryResult.reserved()).containsExactly("doc-repeat");
        assertThat(retryResult.committedDuplicates()).containsExactly("doc-repeat");
        assertThat(retryResult.busyConflicts()).isEmpty();
    }

    @Test
    void renewBatchRequiresOwnershipOfEveryReservedDocument() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner = "cmd-renew";
        List<SourceReservationItem> items =
                List.of(
                        new SourceReservationItem("doc-renew-1", "hash-1", Map.of("amount", "100")),
                        new SourceReservationItem("doc-renew-2", "hash-2", Map.of("amount", "200")));
        adapter.reserveBatch(userId, accountId, providerCode, owner, items);

        assertThat(adapter.renewBatch(owner, List.of("doc-renew-1", "doc-renew-2"))).isTrue();

        database
                .getCollection(MongoIndexInitializer.COLLECTION_NAME)
                .updateOne(
                        new Document("_id", "doc-renew-2"),
                        new Document("$set", new Document("reservationOwner", "another-owner")));

        assertThat(adapter.renewBatch(owner, List.of("doc-renew-1", "doc-renew-2"))).isFalse();
    }

    @Test
    void sourceCleanupDeletesOnlyTheSnapshottedDocumentVersion() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        short providerCode = 101;
        String owner = "cmd-cleanup-version";
        SourceReservationItem item =
                new SourceReservationItem("doc-cleanup", "hash-cleanup", Map.of("amount", "100"));
        adapter.reserveBatch(userId, accountId, providerCode, owner, List.of(item));
        adapter.releaseBatch(owner);

        Map<String, String> cleanupSnapshot = adapter.findSourceDocumentVersionsByUserId(userId);
        adapter.reserveBatch(userId, accountId, providerCode, "cmd-reclaimed", List.of(item));
        adapter.finalizeBatch("cmd-reclaimed", Map.of("doc-cleanup", UUID.randomUUID()));

        adapter.purgeSourceDocumentVersions(userId, cleanupSnapshot);

        assertThat(adapter.loadSourcePayload(userId, accountId, providerCode, "doc-cleanup"))
                .isPresent();
    }

    @Test
    void sourceCleanupSnapshotExcludesActiveReservations() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        SourceReservationItem item =
                new SourceReservationItem("doc-active", "hash-active", Map.of("amount", "100"));
        adapter.reserveBatch(userId, accountId, (short) 101, "cmd-active", List.of(item));

        assertThat(adapter.findSourceDocumentVersionsByUserId(userId)).doesNotContainKey("doc-active");
    }
}
