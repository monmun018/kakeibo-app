package kakeibo.contexts.dataportability.shared.domain;

/** Enumerates file output serialization formats supported by the data portability subsystem. */
public enum ExportFormat {
    CSV("text/csv; charset=UTF-8", ".csv"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ".xlsx"),
    JSON_ZIP("application/zip", ".zip");

    private final String mediaType;
    private final String extension;

    ExportFormat(String mediaType, String extension) {
        this.mediaType = mediaType;
        this.extension = extension;
    }

    /** Returns the HTTP Content-Type media type for this format. */
    public String mediaType() {
        return mediaType;
    }

    /** Returns the standard file extension including the leading dot. */
    public String extension() {
        return extension;
    }
}
