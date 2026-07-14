import { type Locale, defaultLocale, translations } from "./translations";

export const LOCALE_COOKIE_NAME = "kakeibo_locale";

export function isLocale(value: string | null | undefined): value is Locale {
  return typeof value === "string" && Object.hasOwn(translations, value);
}

export function resolveLocale(value: string | null | undefined): Locale {
  return isLocale(value) ? value : defaultLocale;
}
