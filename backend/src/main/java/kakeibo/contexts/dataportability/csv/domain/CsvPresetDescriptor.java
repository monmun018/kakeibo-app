package kakeibo.contexts.dataportability.csv.domain;

import java.util.List;

/** Describes one registered CSV preset and its supported input properties. */
public record CsvPresetDescriptor(
        String presetId,
        int schemaVersion,
        String label,
        String description,
        List<String> supportedEncodings,
        List<String> supportedDelimiters,
        List<CsvPresetOptionSpec> options) {

    /** Describes one configurable option exposed by a preset adapter. */
    public record CsvPresetOptionSpec(
            String key, String label, String description, String type, Object defaultValue) {}
}
