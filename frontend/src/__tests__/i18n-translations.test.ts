import { describe, expect, it } from "vitest";
import { defaultLocale, translations, type Locale } from "../i18n/translations";
import { enTranslations } from "../i18n/locales/en";
import { jaTranslations } from "../i18n/locales/ja";
import { viTranslations } from "../i18n/locales/vi";

function collectLeafEntries(dictionary: Record<string, unknown>, prefix = ""): Array<[string, unknown]> {
  return Object.entries(dictionary).flatMap(([key, value]) => {
    const path = prefix ? `${prefix}.${key}` : key;
    if (value !== null && typeof value === "object" && !Array.isArray(value)) {
      return collectLeafEntries(value as Record<string, unknown>, path);
    }
    return [[path, value]];
  });
}

describe("i18n translations barrel and locale modules", () => {
  it("preserves defaultLocale and re-exports all three locale dictionaries", () => {
    const locales: Locale[] = ["en", "ja", "vi"];
    expect(defaultLocale).toBe("en");
    expect(Object.keys(translations)).toEqual(locales);
    expect(translations.en).toBe(enTranslations);
    expect(translations.ja).toBe(jaTranslations);
    expect(translations.vi).toBe(viTranslations);
  });

  it("maintains identical top-level translation namespaces across en, ja, and vi", () => {
    const enKeys = Object.keys(translations.en).sort();
    const jaKeys = Object.keys(translations.ja).sort();
    const viKeys = Object.keys(translations.vi).sort();

    expect(jaKeys).toEqual(enKeys);
    expect(viKeys).toEqual(enKeys);
  });

  it("maintains full recursive key parity and non-empty strings across en, ja, and vi", () => {
    const enEntries = collectLeafEntries(translations.en);
    const jaEntries = collectLeafEntries(translations.ja);
    const viEntries = collectLeafEntries(translations.vi);

    const enKeys = enEntries.map(([key]) => key).sort();
    const jaKeys = jaEntries.map(([key]) => key).sort();
    const viKeys = viEntries.map(([key]) => key).sort();

    expect(jaKeys).toEqual(enKeys);
    expect(viKeys).toEqual(enKeys);

    for (const [locale, entries] of [
      ["en", enEntries],
      ["ja", jaEntries],
      ["vi", viEntries],
    ] as const) {
      const invalid = entries
        .filter(([, value]) => typeof value !== "string" || value.trim().length === 0)
        .map(([key]) => key);
      expect(invalid, `invalid or empty i18n entries in ${locale}`).toEqual([]);
    }
  });

  it("defines common.retry across en, ja, and vi locales", () => {
    expect(translations.en.common.retry).toBe("Retry");
    expect(translations.ja.common.retry).toBe("再試行");
    expect(translations.vi.common.retry).toBe("Thử lại");
  });
});
