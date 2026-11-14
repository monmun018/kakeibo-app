package kakeibo.contexts.dataportability.backup.application;

import java.util.Map;

/**
 * Conflict exception raised when a backup restore is blocked by target database constraints,
 * active cleanups, cross-user UUID collisions, or unsafe merge remapping.
 */
public class RestoreTargetConflictException extends IllegalStateException {

    public static final String CODE_DEPENDENCIES_BLOCK_CLEAN = "RESTORE_DEPENDENCIES_BLOCK_CLEAN";
    public static final String CODE_ID_CONFLICT = "RESTORE_ID_CONFLICT";
    public static final String CODE_TRANSFER_ACCOUNT_CONFLICT =
            "RESTORE_TRANSFER_ACCOUNT_CONFLICT";
    public static final String CODE_SOURCE_ACCOUNT_REMAP_UNSAFE = "SOURCE_ACCOUNT_REMAP_UNSAFE";
    public static final String CODE_CLEANUP_PENDING = "RESTORE_CLEANUP_PENDING";

    private final String errorCode;
    private final Map<String, Object> details;

    /** Creates a target-conflict exception mapped to HTTP 409 with structured details. */
    public RestoreTargetConflictException(
            String errorCode, String message, Map<String, Object> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = details != null ? Map.copyOf(details) : Map.of();
    }

    /** Returns the stable wire error code exposed in {@code ApiErrorResponse}. */
    public String errorCode() {
        return errorCode;
    }

    /** Returns structured metadata describing the conflict cause. */
    public Map<String, Object> details() {
        return details;
    }
}
