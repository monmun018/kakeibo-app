import { describe, expect, it } from "vitest";
import { defaultLocale, translations, type Locale } from "../i18n/translations";
import { enTranslations } from "../i18n/locales/en";
import { jaTranslations } from "../i18n/locales/ja";
import { viTranslations } from "../i18n/locales/vi";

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
});
