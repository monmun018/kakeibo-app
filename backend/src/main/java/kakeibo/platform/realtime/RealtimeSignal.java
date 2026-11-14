package kakeibo.platform.realtime;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Canonical thin realtime signal envelope pushed over the shared SSE channel so frontend clients
 * can invalidate targeted queries or trigger isolated adapter listeners.
 *
 * @param type adapter-owned signal name (for example {@code notification.changed})
 * @param schemaVersion positive signal schema version used by adapters to validate compatibility
 * @param occurredAt timestamp when the underlying domain change occurred
 * @param resourceId optional affected resource identifier when relevant to cache invalidation
 * @param eventId optional stable signal identifier when replay or deduplication is required
 * @param payload optional supplemental metadata map; omitted on pure thin signals
 */
public record RealtimeSignal(
        String type,
        int schemaVersion,
        OffsetDateTime occurredAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) String resourceId,
        @JsonInclude(JsonInclude.Include.NON_NULL) String eventId,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, Object> payload) {

    /** Initial schema version used for newly introduced thin realtime signals. */
    public static final int DEFAULT_SCHEMA_VERSION = 1;

    /**
     * Validates core envelope invariants and normalizes optional payload maps to an immutable view.
     */
    public RealtimeSignal {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Realtime signal type must not be blank");
        }
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("Realtime signal schemaVersion must be positive");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("Realtime signal occurredAt must not be null");
        }
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }

    /**
     * Builds a pure version-1 thin signal without supplemental payload fields.
     *
     * @param type signal name
     * @param resourceId optional affected resource identifier
     * @param eventId optional stable deduplication identifier
     * @param occurredAt event timestamp
     * @return immutable thin signal
     */
    public static RealtimeSignal thin(
            String type, String resourceId, String eventId, OffsetDateTime occurredAt) {
        return new RealtimeSignal(
                type, DEFAULT_SCHEMA_VERSION, occurredAt, resourceId, eventId, Map.of());
    }

    /**
     * Builds a pure version-1 thin signal scoped only by signal type and timestamp.
     *
     * @param type signal name
     * @param occurredAt event timestamp
     * @return immutable thin signal
     */
    public static RealtimeSignal thin(String type, OffsetDateTime occurredAt) {
        return thin(type, null, null, occurredAt);
    }
}
