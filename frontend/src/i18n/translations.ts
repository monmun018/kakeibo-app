"use client";

import { enTranslations } from "./locales/en";
import { jaTranslations } from "./locales/ja";
import { viTranslations } from "./locales/vi";

export type Locale = "en" | "ja" | "vi";

export const defaultLocale: Locale = "en";

export const translations: Record<Locale, Record<string, any>> = {
  en: enTranslations,
  ja: jaTranslations,
  vi: viTranslations,
};
