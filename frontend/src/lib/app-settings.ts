"use client";

export type ThemeMode = "light" | "dark";
export type AppSettings = { preferredCurrency: string; theme: ThemeMode };

const STORAGE_KEY = "appSettings:v1";
const defaultSettings: AppSettings = { preferredCurrency: "VND", theme: "light" };

export function loadAppSettings(): AppSettings {
  if (typeof window === "undefined") return defaultSettings;
  try {
    const raw = JSON.parse(localStorage.getItem(STORAGE_KEY) || "null") as Partial<AppSettings> | null;
    return {
      preferredCurrency:
        typeof raw?.preferredCurrency === "string"
          ? raw.preferredCurrency
          : defaultSettings.preferredCurrency,
      theme: raw?.theme === "dark" ? "dark" : "light",
    };
  } catch {
    return defaultSettings;
  }
}

export function saveAppSettings(next: AppSettings) {
  if (typeof window !== "undefined") localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
}

export function applyThemeToDocument(theme: ThemeMode) {
  if (typeof document === "undefined") return;
  document.documentElement.classList.toggle("dark", theme === "dark");
}
