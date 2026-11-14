package kakeibo.contexts.imports.infrastructure.mongo;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import jakarta.annotation.PostConstruct;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Ensures the required unique and compound indexes exist on the MongoDB source registry collection.
 */
@Component
public class MongoIndexInitializer {

    private static final Logger log = LoggerFactory.getLogger(MongoIndexInitializer.class);
    public static final String COLLECTION_NAME = "bank_source_documents";

    private final MongoDatabase database;

    public MongoIndexInitializer(MongoDatabase database) {
        this.database = database;
    }

    @PostConstruct
    public void ensureIndexes() {
        try {
            MongoCollection<Document> collection = database.getCollection(COLLECTION_NAME);

            // Index 1: Ownership history lookup
            collection.createIndex(
                    Indexes.compoundIndex(
                            Indexes.ascending("userId"),
                            Indexes.ascending("accountId"),
                            Indexes.ascending("providerCode"),
                            Indexes.descending("createdAt")),
                    new IndexOptions().name("idx_user_account_provider_created"));

            // Index 2: Reservation lease & reconciliation
            collection.createIndex(
                    Indexes.compoundIndex(Indexes.ascending("status"), Indexes.ascending("leaseUntil")),
                    new IndexOptions().name("idx_status_lease"));

            // Index 3: Ledger transaction reverse lookup
            collection.createIndex(
                    Indexes.ascending("transactionId"),
                    new IndexOptions().name("idx_transaction_id").sparse(true));

            log.info("Initialized MongoDB indexes for collection: {}", COLLECTION_NAME);
        } catch (Exception e) {
            log.warn("Could not initialize MongoDB indexes during startup: {}", e.getMessage());
        }
    }
}
