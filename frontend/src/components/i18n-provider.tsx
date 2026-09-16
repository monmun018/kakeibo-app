"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { Locale, defaultLocale, translations } from "../i18n/translations";

type I18nContextValue = {
  lang: Locale;
  setLang: (lang: Locale) => void;
  t: (key: string, params?: Record<string, string | number>) => string;
  locales: Locale[];
};

const I18nContext = createContext<I18nContextValue | undefined>(undefined);
const STORAGE_KEY = "lang";

function resolveKey(lang: Locale, key: string): string | undefined {
  const dict = translations[lang];
  return key
    .split(".")
    .reduce<any>((acc, part) => (acc && acc[part] !== undefined ? acc[part] : undefined), dict);
}

export function translate(lang: Locale, key: string, params?: Record<string, string | number>) {
  const value = resolveKey(lang, key) ?? resolveKey(defaultLocale, key);
  if (typeof value !== "string") return key;
  return value.replace(/\{(\w+)\}/g, (match, name: string) =>
    params?.[name] === undefined ? match : String(params[name]),
  );
}

export function I18nProvider({ children }: { children: React.ReactNode }) {
  const [lang, setLangState] = useState<Locale>(defaultLocale);

  useEffect(() => {
    const saved = typeof window !== "undefined" ? (localStorage.getItem(STORAGE_KEY) as Locale | null) : null;
    if (saved && translations[saved]) {
      setLangState(saved);
      document.documentElement.lang = saved;
      return;
    }
    const browser = typeof navigator !== "undefined" ? navigator.language.slice(0, 2) : "en";
    const match = (["en", "ja", "vi"] as Locale[]).find((l) => browser.startsWith(l));
    const initial = match || defaultLocale;
    setLangState(initial);
    document.documentElement.lang = initial;
  }, []);

  const setLang = (next: Locale) => {
    setLangState(next);
    if (typeof window !== "undefined") {
      localStorage.setItem(STORAGE_KEY, next);
      document.documentElement.lang = next;
    }
  };

  const t = useCallback(
    (key: string, params?: Record<string, string | number>) => {
      return translate(lang, key, params);
    },
    [lang],
  );

  const value = useMemo(
    () => ({ lang, setLang, t, locales: Object.keys(translations) as Locale[] }),
    [lang, t],
  );

  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useI18n() {
  const ctx = useContext(I18nContext);
  if (!ctx) {
    throw new Error("useI18n must be used within I18nProvider");
  }
  return ctx;
}

export function useOptionalI18n(): I18nContextValue {
  const ctx = useContext(I18nContext);
  if (ctx) {
    return ctx;
  }
  return {
    lang: defaultLocale,
    setLang: () => {},
    t: (key: string, params?: Record<string, string | number>) => translate(defaultLocale, key, params),
    locales: Object.keys(translations) as Locale[],
  };
}
