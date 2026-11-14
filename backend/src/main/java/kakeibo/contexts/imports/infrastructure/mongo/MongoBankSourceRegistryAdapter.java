package kakeibo.contexts.imports.infrastructure.mongo;

import com.mongodb.MongoException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.mongodb.client.result.UpdateResult;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** MongoDB adapter for immutable bank-source documents and reservation leases. */
@Component
public class MongoBankSourceRegistryAdapter implements BankSourceRegistryPort {

    private static final Logger log = LoggerFactory.getLogger(MongoBankSourceRegistryAdapter.class);
    private static final String STATUS_RESERVED = "RESERVED";
    private static final String STATUS_COMMITTED = "COMMITTED";
    private static final String STATUS_FAILED = "FAILED";
    private static final int SOURCE_CLEANUP_DELETE_BATCH_SIZE = 500;
    private static final String SOURCE_VERSION_SEPARATOR = "|";

    private final MongoDatabase database;
    private final long leaseSeconds;

    /** Constructs the registry adapter with the configured reservation lease duration. */
    public MongoBankSourceRegistryAdapter(
            MongoDatabase database,
            @Value("${app.bank-imports.mongo.reservation-lease-seconds:300}") long leaseSeconds) {
        this.database = database;
        this.leaseSeconds = leaseSeconds;
    }

    private MongoCollection<Document> getCollection() {
        return database.getCollection(MongoIndexInitializer.COLLECTION_NAME);
    }

    @Override
    public DuplicateCheckResult checkDuplicates(
            UUID userId, UUID accountId, short providerCode, List<String> sourceDocumentIds) {
        if (sourceDocumentIds == null || sourceDocumentIds.isEmpty()) {
            return new DuplicateCheckResult(Map.of());
        }
        Map<String, String> result = new HashMap<>();
        for (String id : sourceDocumentIds) {
            result.put(id, "NEW");
        }

        Bson filter =
                Filters.and(
                        Filters.in("_id", sourceDocumentIds),
                        Filters.eq("userId", userId.toString()),
                        Filters.eq("accountId", accountId.toString()),
                        Filters.eq("providerCode", (int) providerCode));

        for (Document doc : getCollection().find(filter)) {
            String id = doc.getString("_id");
            String status = doc.getString("status");
            if (STATUS_COMMITTED.equals(status)) {
                result.put(id, "COMMITTED");
            } else if (STATUS_RESERVED.equals(status)) {
                Date leaseUntil = doc.getDate("leaseUntil");
                if (leaseUntil != null && leaseUntil.toInstant().isAfter(Instant.now())) {
                    result.put(id, "RESERVED");
                }
            }
        }
        return new DuplicateCheckResult(result);
    }

    @Override
    public BatchReservationResult reserveBatch(
            UUID userId,
            UUID accountId,
            short providerCode,
            String reservationOwner,
            List<SourceReservationItem> items) {
        List<String> reserved = new ArrayList<>();
        List<String> committedDuplicates = new ArrayList<>();
        List<String> busyConflicts = new ArrayList<>();

        Instant now = Instant.now();
        Instant leaseUntil = now.plus(leaseSeconds, ChronoUnit.SECONDS);

        MongoCollection<Document> collection = getCollection();

        for (SourceReservationItem item : items) {
            String docId = item.sourceDocumentId();

            // Step 1: Prevent duplicate processing if already reserved in this batch invocation
            if (reserved.contains(docId)) {
                committedDuplicates.add(docId);
                continue;
            }

            Document newDoc =
                    new Document("_id", docId)
                            .append("userId", userId.toString())
                            .append("accountId", accountId.toString())
                            .append("providerCode", (int) providerCode)
                            .append("schemaVersion", 1)
                            .append("hashVersion", 1)
                            .append("sourceRowHash", item.sourceRowHash())
                            .append("status", STATUS_RESERVED)
                            .append("reservationOwner", reservationOwner)
                            .append("leaseUntil", Date.from(leaseUntil))
                            .append("transactionId", null)
                            .append("payload", new Document(item.payload()))
                            .append("createdAt", Date.from(now))
                            .append("committedAt", null);
            try {
                collection.insertOne(newDoc);
                reserved.add(docId);
            } catch (MongoException e) {
                Document existing = collection.find(Filters.eq("_id", docId)).first();
                if (existing == null) {
                    throw e;
                }
                verifyImmutableDoc(existing, userId, accountId, providerCode, item);
                handleExistingDoc(
                        existing, reservationOwner, leaseUntil, reserved, committedDuplicates, busyConflicts);
            }
        }

        return new BatchReservationResult(reserved, committedDuplicates, busyConflicts);
    }

    private void verifyImmutableDoc(
            Document doc, UUID userId, UUID accountId, short providerCode, SourceReservationItem item) {
        String docUserId = doc.getString("userId");
        String docAccountId = doc.getString("accountId");
        Integer docProvider = doc.getInteger("providerCode");
        String docRowHash = doc.getString("sourceRowHash");
        Document docPayload = doc.get("payload", Document.class);

        if (!userId.toString().equals(docUserId)
                || !accountId.toString().equals(docAccountId)
                || docProvider == null
                || docProvider != (int) providerCode
                || !Objects.equals(item.sourceRowHash(), docRowHash)
                || !isPayloadEqual(docPayload, item.payload())) {
            throw new IllegalStateException(
                    "SOURCE_INTEGRITY_ERROR: Document "
                            + item.sourceDocumentId()
                            + " immutable identity or payload mismatch on retry/conflict");
        }
    }

    private boolean isPayloadEqual(Document docPayload, Map<String, Object> itemPayload) {
        if (docPayload == null && itemPayload == null) return true;
        if (docPayload == null || itemPayload == null) return false;
        if (docPayload.size() != itemPayload.size()) return false;
        for (Map.Entry<String, Object> entry : itemPayload.entrySet()) {
            Object expectedVal = entry.getValue();
            Object actualVal = docPayload.get(entry.getKey());
            if (!Objects.equals(Objects.toString(actualVal, ""), Objects.toString(expectedVal, ""))) {
                return false;
            }
        }
        return true;
    }

    private void handleExistingDoc(
            Document existing,
            String reservationOwner,
            Instant leaseUntil,
            List<String> reserved,
            List<String> committedDuplicates,
            List<String> busyConflicts) {
        if (existing == null) {
            return;
        }
        String docId = existing.getString("_id");
        String status = existing.getString("status");
        String currentOwner = existing.getString("reservationOwner");
        Date leaseDate = existing.getDate("leaseUntil");
        Instant currentLease = leaseDate != null ? leaseDate.toInstant() : Instant.EPOCH;

        if (STATUS_COMMITTED.equals(status)) {
            committedDuplicates.add(docId);
        } else if (STATUS_RESERVED.equals(status)) {
            if (reservationOwner.equals(currentOwner)) {
                if (reserved.contains(docId)) {
                    committedDuplicates.add(docId);
                    return;
                }
                // Same owner retry: renew lease and accept reservation
                UpdateResult updateResult =
                        getCollection()
                                .updateOne(
                                        Filters.and(
                                                Filters.eq("_id", docId),
                                                Filters.eq("status", STATUS_RESERVED),
                                                Filters.eq("reservationOwner", reservationOwner)),
                                        Updates.set("leaseUntil", Date.from(leaseUntil)));
                if (updateResult.getMatchedCount() > 0) {
                    reserved.add(docId);
                } else {
                    busyConflicts.add(docId);
                }
            } else if (currentLease.isAfter(Instant.now())) {
                // Foreign active reservation
                busyConflicts.add(docId);
            } else {
                // Stale lease expired: take over reservation atomically
                long modified =
                        getCollection()
                                .updateOne(
                                        Filters.and(
                                                Filters.eq("_id", docId),
                                                Filters.eq("status", STATUS_RESERVED),
                                                Filters.eq("reservationOwner", currentOwner),
                                                Filters.lte("leaseUntil", Date.from(Instant.now()))),
                                        Updates.combine(
                                                Updates.set("reservationOwner", reservationOwner),
                                                Updates.set("leaseUntil", Date.from(leaseUntil))))
                                .getModifiedCount();
                if (modified > 0) {
                    reserved.add(docId);
                } else {
                    busyConflicts.add(docId);
                }
            }
        } else if (STATUS_FAILED.equals(status)) {
            // Re-claim previously failed document
            long modified =
                    getCollection()
                            .updateOne(
                                    Filters.and(Filters.eq("_id", docId), Filters.eq("status", STATUS_FAILED)),
                                    Updates.combine(
                                            Updates.set("status", STATUS_RESERVED),
                                            Updates.set("reservationOwner", reservationOwner),
                                            Updates.set("leaseUntil", Date.from(leaseUntil))))
                            .getModifiedCount();
            if (modified > 0) {
                reserved.add(docId);
            } else {
                busyConflicts.add(docId);
            }
        }
    }

    @Override
    public int finalizeBatch(String reservationOwner, Map<String, UUID> sourceDocIdToTxIdMap) {
        if (sourceDocIdToTxIdMap == null || sourceDocIdToTxIdMap.isEmpty()) {
            return 0;
        }
        int finalizedCount = 0;
        Instant now = Instant.now();
        for (Map.Entry<String, UUID> entry : sourceDocIdToTxIdMap.entrySet()) {
            String docId = entry.getKey();
            UUID txId = entry.getValue();

            long updated =
                    getCollection()
                            .updateOne(
                                    Filters.and(
                                            Filters.eq("_id", docId),
                                            Filters.eq("reservationOwner", reservationOwner),
                                            Filters.eq("status", STATUS_RESERVED)),
                                    Updates.combine(
                                            Updates.set("status", STATUS_COMMITTED),
                                            Updates.set("transactionId", txId.toString()),
                                            Updates.set("committedAt", Date.from(now))))
                            .getModifiedCount();
            if (updated > 0) {
                finalizedCount++;
            }
        }
        return finalizedCount;
    }

    @Override
    public boolean renewBatch(String reservationOwner, List<String> sourceDocumentIds) {
        if (reservationOwner == null
                || reservationOwner.isBlank()
                || sourceDocumentIds == null
                || sourceDocumentIds.isEmpty()) {
            return false;
        }

        List<String> distinctDocumentIds = new ArrayList<>(new LinkedHashSet<>(sourceDocumentIds));
        Instant leaseUntil = Instant.now().plus(leaseSeconds, ChronoUnit.SECONDS);
        long matched =
                getCollection()
                        .updateMany(
                                Filters.and(
                                        Filters.in("_id", distinctDocumentIds),
                                        Filters.eq("reservationOwner", reservationOwner),
                                        Filters.eq("status", STATUS_RESERVED)),
                                Updates.set("leaseUntil", Date.from(leaseUntil)))
                        .getMatchedCount();
        return matched == distinctDocumentIds.size();
    }

    @Override
    public void releaseBatch(String reservationOwner) {
        getCollection()
                .updateMany(
                        Filters.and(
                                Filters.eq("reservationOwner", reservationOwner),
                                Filters.eq("status", STATUS_RESERVED)),
                        Updates.set("status", STATUS_FAILED));
    }

    @Override
    public Optional<Map<String, Object>> loadSourcePayload(
            UUID userId, UUID accountId, short providerCode, String sourceDocumentId) {
        Bson filter =
                Filters.and(
                        Filters.eq("_id", sourceDocumentId),
                        Filters.eq("userId", userId.toString()),
                        Filters.eq("accountId", accountId.toString()),
                        Filters.eq("providerCode", (int) providerCode),
                        Filters.eq("status", STATUS_COMMITTED));

        Document doc = getCollection().find(filter).first();
        if (doc == null) {
            return Optional.empty();
        }
        Document payloadDoc = doc.get("payload", Document.class);
        return Optional.ofNullable(payloadDoc != null ? new HashMap<>(payloadDoc) : null);
    }

    @Override
    public void purgeByUserId(UUID userId) {
        getCollection().deleteMany(Filters.eq("userId", userId.toString()));
    }

    @Override
    public Map<String, String> findSourceDocumentVersionsByUserId(UUID userId) {
        Map<String, String> versions = new LinkedHashMap<>();
        for (Document document :
                getCollection()
                        .find(
                                Filters.and(
                                        Filters.eq("userId", userId.toString()),
                                        Filters.in("status", STATUS_COMMITTED, STATUS_FAILED)))
                        .projection(new Document("_id", 1).append("createdAt", 1).append("status", 1))) {
            Date createdAt = document.getDate("createdAt");
            String status = document.getString("status");
            if (createdAt != null && status != null) {
                versions.put(
                        document.getString("_id"),
                        createdAt.toInstant().toEpochMilli() + SOURCE_VERSION_SEPARATOR + status);
            }
        }
        return versions;
    }

    @Override
    public void purgeSourceDocumentVersions(UUID userId, Map<String, String> sourceDocumentVersions) {
        if (sourceDocumentVersions == null || sourceDocumentVersions.isEmpty()) {
            return;
        }

        List<Map.Entry<String, String>> targets = new ArrayList<>(sourceDocumentVersions.entrySet());
        for (int offset = 0; offset < targets.size(); offset += SOURCE_CLEANUP_DELETE_BATCH_SIZE) {
            int end = Math.min(offset + SOURCE_CLEANUP_DELETE_BATCH_SIZE, targets.size());
            List<Bson> versionFilters =
                    targets.subList(offset, end).stream()
                            .map(this::sourceDocumentVersionFilter)
                            .flatMap(Optional::stream)
                            .toList();
            if (!versionFilters.isEmpty()) {
                getCollection()
                        .deleteMany(
                                Filters.and(Filters.eq("userId", userId.toString()), Filters.or(versionFilters)));
            }
        }
    }

    /**
     * Decodes an opaque cleanup token into an exact ID, creation time, and lifecycle-state filter.
     */
    private Optional<Bson> sourceDocumentVersionFilter(Map.Entry<String, String> entry) {
        if (entry.getKey() == null || entry.getValue() == null) {
            return Optional.empty();
        }
        int separatorIndex = entry.getValue().lastIndexOf(SOURCE_VERSION_SEPARATOR);
        if (separatorIndex <= 0 || separatorIndex == entry.getValue().length() - 1) {
            return Optional.empty();
        }
        try {
            long createdAtEpochMillis = Long.parseLong(entry.getValue().substring(0, separatorIndex));
            String status = entry.getValue().substring(separatorIndex + 1);
            if (!STATUS_COMMITTED.equals(status) && !STATUS_FAILED.equals(status)) {
                return Optional.empty();
            }
            return Optional.of(
                    Filters.and(
                            Filters.eq("_id", entry.getKey()),
                            Filters.eq("createdAt", new Date(createdAtEpochMillis)),
                            Filters.eq("status", status)));
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    @Override
    public void purgeByAccountId(
            UUID userId, UUID accountId, java.util.Set<String> retainedReferences) {
        getCollection()
                .deleteMany(
                        Filters.and(
                                Filters.eq("userId", userId.toString()),
                                Filters.eq("accountId", accountId.toString()),
                                Filters.nin("_id", retainedReferences)));
    }

    @Override
    public StaleReconciliationResult reconcileStaleReservations(
            Instant cutoff, LedgerTransactionLookup lookup) {
        Bson filter =
                Filters.and(
                        Filters.eq("status", STATUS_RESERVED), Filters.lt("leaseUntil", Date.from(cutoff)));

        int recovered = 0;
        int released = 0;
        int mismatch = 0;

        for (Document doc : getCollection().find(filter)) {
            String docId = doc.getString("_id");
            String reservationOwner = doc.getString("reservationOwner");
            Date observedLease = doc.getDate("leaseUntil");
            Bson observedReservation =
                    Filters.and(
                            Filters.eq("_id", docId),
                            Filters.eq("status", STATUS_RESERVED),
                            Filters.eq("reservationOwner", reservationOwner),
                            Filters.eq("leaseUntil", observedLease));
            Optional<UUID> txIdOpt = lookup.findTransactionIdBySourceDocRef(docId);
            if (txIdOpt.isPresent()) {
                long updated =
                        getCollection()
                                .updateOne(
                                        observedReservation,
                                        Updates.combine(
                                                Updates.set("status", STATUS_COMMITTED),
                                                Updates.set("transactionId", txIdOpt.get().toString()),
                                                Updates.set("committedAt", Date.from(Instant.now()))))
                                .getModifiedCount();
                if (updated > 0) {
                    recovered++;
                } else {
                    mismatch++;
                }
            } else {
                long updated =
                        getCollection()
                                .updateOne(observedReservation, Updates.set("status", STATUS_FAILED))
                                .getModifiedCount();
                if (updated > 0) {
                    released++;
                } else {
                    mismatch++;
                }
            }
        }

        return new StaleReconciliationResult(recovered, released, mismatch);
    }
}
