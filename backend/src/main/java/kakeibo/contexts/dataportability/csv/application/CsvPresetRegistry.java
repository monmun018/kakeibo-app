package kakeibo.contexts.dataportability.csv.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import org.springframework.stereotype.Component;

/** Registry managing registered {@link CsvPresetAdapter} instances keyed by {@code (presetId, schemaVersion)}. */
@Component
public class CsvPresetRegistry {

    private final Map<PresetKey, CsvPresetAdapter> adaptersByKey;
    private final List<CsvPresetAdapter> orderedAdapters;

    /** Registers all discovered preset adapters and enforces unique {@code (presetId, schemaVersion)} pairs. */
    public CsvPresetRegistry(List<CsvPresetAdapter> adapters) {
        Map<PresetKey, CsvPresetAdapter> keyMap = new LinkedHashMap<>();
        List<CsvPresetAdapter> sorted =
                adapters.stream()
                        .sorted(
                                Comparator.comparing((CsvPresetAdapter a) -> a.descriptor().presetId())
                                        .thenComparingInt(a -> a.descriptor().schemaVersion()))
                        .toList();

        for (CsvPresetAdapter adapter : sorted) {
            CsvPresetDescriptor desc = adapter.descriptor();
            PresetKey key = new PresetKey(desc.presetId().trim().toUpperCase(Locale.ROOT), desc.schemaVersion());
            if (keyMap.containsKey(key)) {
                throw new IllegalStateException(
                        "Duplicate CSV preset registration for ("
                                + key.presetId()
                                + ", v"
                                + key.schemaVersion()
                                + ")");
            }
            keyMap.put(key, adapter);
        }

        this.adaptersByKey = Map.copyOf(keyMap);
        this.orderedAdapters = List.copyOf(sorted);
    }

    /** Lists descriptors for the active (highest version) adapter of each registered preset. */
    public List<CsvPresetDescriptor> listDescriptors() {
        Map<String, CsvPresetAdapter> latestById = new LinkedHashMap<>();
        for (CsvPresetAdapter adapter : orderedAdapters) {
            latestById.put(adapter.descriptor().presetId(), adapter);
        }
        return latestById.values().stream().map(CsvPresetAdapter::descriptor).toList();
    }

    /** Resolves the adapter to handle a new upload, either by explicit preset ID or auto-detection. */
    public CsvPresetAdapter resolveForUpload(List<String> headers, String requestedPresetId) {
        if (requestedPresetId != null && !requestedPresetId.isBlank()) {
            return resolveExplicitPreset(headers, requestedPresetId.trim().toUpperCase(Locale.ROOT));
        }
        return resolveAutoDetected(headers);
    }

    /** Resolves the exact {@code (presetId, schemaVersion)} adapter saved on an existing session. */
    public CsvPresetAdapter requireForSession(String presetId, Integer schemaVersion) {
        if (presetId == null || presetId.isBlank() || schemaVersion == null) {
            throw new CsvSessionReuploadRequiredException(
                    "This CSV import session predates preset support. Please re-upload the CSV file.");
        }
        PresetKey key = new PresetKey(presetId.trim().toUpperCase(Locale.ROOT), schemaVersion);
        CsvPresetAdapter adapter = adaptersByKey.get(key);
        if (adapter == null) {
            throw new CsvSessionReuploadRequiredException(
                    "The preset version for this CSV session is no longer active. Please re-upload the CSV file.");
        }
        return adapter;
    }

    private CsvPresetAdapter resolveExplicitPreset(List<String> headers, String presetId) {
        Optional<CsvPresetAdapter> latest =
                orderedAdapters.stream()
                        .filter(a -> a.descriptor().presetId().equalsIgnoreCase(presetId))
                        .reduce((first, second) -> second);

        if (latest.isEmpty()) {
            throw new CsvPresetException(
                    "CSV_PRESET_UNSUPPORTED",
                    "Unsupported CSV preset: " + presetId,
                    Map.of(
                            "requestedPresetId",
                            presetId,
                            "supportedPresets",
                            listDescriptors().stream().map(CsvPresetDescriptor::presetId).toList()));
        }

        CsvPresetAdapter adapter = latest.get();
        CsvHeaderMatch match = adapter.match(headers);
        if (match.status() == CsvHeaderMatch.Status.MATCHED) {
            return adapter;
        }

        Map<String, Object> details = new HashMap<>();
        details.put("requestedPresetId", adapter.descriptor().presetId());
        details.put("missingColumns", match.missingColumns());
        details.put("duplicateColumns", match.duplicateColumns());
        if (match.diagnosticCode() != null) {
            details.put("diagnosticCode", match.diagnosticCode());
        }
        if (match.diagnosticMessage() != null) {
            details.put("diagnosticMessage", match.diagnosticMessage());
        }

        String message =
                match.diagnosticMessage() != null
                        ? match.diagnosticMessage()
                        : "Uploaded file headers do not match preset " + adapter.descriptor().label();
        throw new CsvPresetException("CSV_PRESET_MISMATCH", message, details);
    }

    private CsvPresetAdapter resolveAutoDetected(List<String> headers) {
        List<CsvPresetAdapter> matched = new ArrayList<>();
        List<Map<String, Object>> diagnostics = new ArrayList<>();

        for (CsvPresetAdapter adapter : latestActiveAdapters()) {
            CsvHeaderMatch result = adapter.match(headers);
            if (result.status() == CsvHeaderMatch.Status.MATCHED) {
                matched.add(adapter);
            } else if (result.status() == CsvHeaderMatch.Status.INVALID_HEADER) {
                Map<String, Object> diag = new LinkedHashMap<>();
                diag.put("presetId", adapter.descriptor().presetId());
                diag.put("label", adapter.descriptor().label());
                diag.put("missingColumns", result.missingColumns());
                diag.put("duplicateColumns", result.duplicateColumns());
                if (result.diagnosticCode() != null) {
                    diag.put("diagnosticCode", result.diagnosticCode());
                }
                if (result.diagnosticMessage() != null) {
                    diag.put("diagnosticMessage", result.diagnosticMessage());
                }
                diagnostics.add(diag);
            }
        }

        if (matched.size() == 1) {
            return matched.getFirst();
        }

        if (matched.size() > 1) {
            List<Map<String, Object>> candidates =
                    matched.stream()
                            .map(
                                    a ->
                                            Map.<String, Object>of(
                                                    "presetId", a.descriptor().presetId(),
                                                    "schemaVersion", a.descriptor().schemaVersion(),
                                                    "label", a.descriptor().label()))
                            .toList();
            throw new CsvPresetException(
                    "CSV_PRESET_AMBIGUOUS",
                    "Multiple CSV presets matched this file. Please select the intended preset and re-upload.",
                    Map.of("candidates", candidates));
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put(
                "supportedPresets",
                listDescriptors().stream()
                        .map(d -> Map.of("presetId", d.presetId(), "label", d.label()))
                        .toList());
        if (!diagnostics.isEmpty()) {
            details.put("diagnostics", diagnostics);
        }
        String message =
                !diagnostics.isEmpty() && diagnostics.getFirst().get("diagnosticMessage") != null
                        ? String.valueOf(diagnostics.getFirst().get("diagnosticMessage"))
                        : "CSV format is not supported. Supported presets: PayPay (JP/EN) and Kakeibo Export.";
        throw new CsvPresetException("CSV_PRESET_UNSUPPORTED", message, details);
    }

    private List<CsvPresetAdapter> latestActiveAdapters() {
        Map<String, CsvPresetAdapter> latestById = new LinkedHashMap<>();
        for (CsvPresetAdapter adapter : orderedAdapters) {
            latestById.put(adapter.descriptor().presetId(), adapter);
        }
        return List.copyOf(latestById.values());
    }

    private record PresetKey(String presetId, int schemaVersion) {}
}
