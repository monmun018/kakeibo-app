package kakeibo.contexts.dataportability.csv.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.KakeiboExportCsvAdapter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.PayPayCsvAdapter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class CsvPresetRegistryTest {

    private final PayPayCsvAdapter payPayAdapter = new PayPayCsvAdapter(new ObjectMapper());
    private final KakeiboExportCsvAdapter kakeiboAdapter = new KakeiboExportCsvAdapter();

    @Test
    @DisplayName("Rejects duplicate (presetId, schemaVersion) registrations")
    void rejectsDuplicateRegistration() {
        assertThatThrownBy(() -> new CsvPresetRegistry(List.of(payPayAdapter, payPayAdapter)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate CSV preset registration");
    }

    @Test
    @DisplayName("Auto-detects single matching preset and rejects arbitrary custom headers")
    void autoDetectsAndRejectsUnsupportedHeaders() {
        CsvPresetRegistry registry = new CsvPresetRegistry(List.of(payPayAdapter, kakeiboAdapter));

        CsvPresetAdapter matched =
                registry.resolveForUpload(
                        List.of(
                                "Date & Time",
                                "Amount Outgoing (Yen)",
                                "Amount Incoming (Yen)",
                                "Transaction Type",
                                "Business Name",
                                "Method",
                                "Transaction ID"),
                        null);
        assertThat(matched.descriptor().presetId()).isEqualTo("PAYPAY");

        assertThatThrownBy(
                        () -> registry.resolveForUpload(List.of("Date", "Amount", "Credit Card"), null))
                .isInstanceOf(CsvPresetException.class)
                .extracting("errorCode")
                .isEqualTo("CSV_PRESET_UNSUPPORTED");
    }

    @Test
    @DisplayName("Reports CSV_PRESET_MISMATCH when explicit preset does not match headers")
    void rejectsExplicitPresetMismatch() {
        CsvPresetRegistry registry = new CsvPresetRegistry(List.of(payPayAdapter, kakeiboAdapter));

        assertThatThrownBy(
                        () ->
                                registry.resolveForUpload(
                                        List.of("Date", "Amount", "Credit Card"), "PAYPAY"))
                .isInstanceOf(CsvPresetException.class)
                .extracting("errorCode")
                .isEqualTo("CSV_PRESET_MISMATCH");
    }

    @Test
    @DisplayName("Reports CSV_PRESET_AMBIGUOUS when multiple adapters match the same header")
    void reportsAmbiguousPreset() {
        CsvPresetAdapter duplicateMatcher =
                new CsvPresetAdapter() {
                    @Override
                    public CsvPresetDescriptor descriptor() {
                        return new CsvPresetDescriptor(
                                "ALT_PAYPAY", 1, "Alt PayPay", "Alt", List.of("UTF-8"), List.of(","), List.of());
                    }

                    @Override
                    public CsvHeaderMatch match(List<String> headers) {
                        return payPayAdapter.match(headers);
                    }

                    @Override
                    public Map<String, Object> validateOptions(Map<String, Object> rawOptions) {
                        return Map.of();
                    }

                    @Override
                    public CsvParsedRow parse(
                            CsvRawRow row, List<String> headers, Map<String, Object> normalizedOptions) {
                        return null;
                    }
                };

        CsvPresetRegistry registry =
                new CsvPresetRegistry(List.of(payPayAdapter, duplicateMatcher, kakeiboAdapter));

        assertThatThrownBy(
                        () ->
                                registry.resolveForUpload(
                                        List.of(
                                                "Date & Time",
                                                "Amount Outgoing (Yen)",
                                                "Amount Incoming (Yen)",
                                                "Transaction Type",
                                                "Business Name",
                                                "Method",
                                                "Transaction ID"),
                                        null))
                .isInstanceOf(CsvPresetException.class)
                .extracting("errorCode")
                .isEqualTo("CSV_PRESET_AMBIGUOUS");
    }

    @Test
    @DisplayName("Requires re-upload for legacy null preset sessions")
    void requiresReuploadForLegacySession() {
        CsvPresetRegistry registry = new CsvPresetRegistry(List.of(payPayAdapter, kakeiboAdapter));
        assertThatThrownBy(() -> registry.requireForSession(null, null))
                .isInstanceOf(CsvSessionReuploadRequiredException.class);
    }
}
