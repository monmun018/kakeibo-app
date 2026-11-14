package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.Locale;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;

/** Converts posting status values at the transaction persistence boundary. */
public final class PostingStatusMapper {

    private PostingStatusMapper() {}

    /** Converts the stored lowercase value to the domain posting-status vocabulary. */
    public static PostingStatus toDomain(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("posting status is required");
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "posted" -> PostingStatus.POSTED;
            case "pending" -> PostingStatus.PENDING;
            default -> throw new IllegalArgumentException("posting status must be posted or pending");
        };
    }

    /** Returns the exact lowercase value required by the existing transaction table contract. */
    public static String toStorage(PostingStatus status) {
        if (status == null) {
            throw new IllegalArgumentException("posting status is required");
        }
        return switch (status) {
            case POSTED -> "posted";
            case PENDING -> "pending";
        };
    }
}
