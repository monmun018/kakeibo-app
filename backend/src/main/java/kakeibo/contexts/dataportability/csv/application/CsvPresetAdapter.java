package kakeibo.contexts.dataportability.csv.application;

import java.util.List;
import java.util.Map;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;

/**
 * Stateless contract implemented by each supported CSV preset format adapter.
 *
 * <p>Adapters validate header signatures, normalize preset-specific options, and convert logical
 * CSV rows into normalized candidates, filtered rows, or invalid rows without performing database
 * queries or Ledger writes.
 */
public interface CsvPresetAdapter {

    /** Returns metadata describing this preset, its schema version, and supported input properties. */
    CsvPresetDescriptor descriptor();

    /** Evaluates whether the supplied CSV headers match this preset's schema signature. */
    CsvHeaderMatch match(List<String> headers);

    /** Validates and normalizes preset-specific configuration options. */
    Map<String, Object> validateOptions(Map<String, Object> rawOptions);

    /** Parses and normalizes one logical CSV row using validated preset options. */
    CsvParsedRow parse(CsvRawRow row, List<String> headers, Map<String, Object> normalizedOptions);
}
