package kakeibo.contexts.dataportability.csv.application;

import java.util.List;
import java.util.Map;

/** Read-only query helpers for CSV session inspection and DTO serialization. */
public final class CsvImportSessionViews {

    private CsvImportSessionViews() {}

    /** Represents parsed session preview payload when inspecting an existing pending session. */
    public record SessionInspectionView(
            List<List<String>> previewRows,
            Map<String, Object> presetOptions,
            Map<String, Object> presetMetadata) {}
}
