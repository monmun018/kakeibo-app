package kakeibo.contexts.dataportability.shared.application;

/** Port for appending export job lifecycle integration and domain events to durable storage. */
public interface ExportJobEvents {
    /**
     * Appends an export-completed domain fact inside the owning transaction.
     *
     * @param event the versioned export completion fact to persist
     */
    void append(ExportJobCompletedV1 event);

    /**
     * Appends an export-failed domain fact inside the owning transaction.
     *
     * @param event the versioned export failure fact to persist
     */
    void append(ExportJobFailedV1 event);
}
