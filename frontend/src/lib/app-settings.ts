"use client";

export type ThemeMode = "light" | "dark";

export type AppSettings = {
  preferredCurrency: string; // e.g. VND/JPY/USD
  theme: ThemeMode;
  security: {
    twoFactorEnabled: boolean;
    appLockEnabled: boolean;
    appLockMethod: string; // Face ID / Touch ID
  };
  account: {
    premium: boolean;
  };
  notifications: {
    budgetOverrun: boolean;
    dailyReminder: boolean;
    dailyReminderTime: string; // HH:mm
    weeklySummary: boolean;
    weeklySummaryDay: string; // e.g. "Sun"
    creditCardReminder: boolean;
    creditCardReminderDaysBefore: number;
  };
};

const STORAGE_KEY = "appSettings:v1";

const defaultSettings: AppSettings = {
  preferredCurrency: "VND",
  theme: "light",
  security: {
    twoFactorEnabled: false,
    appLockEnabled: true,
    appLockMethod: "Face ID / Touch ID",
  },
  account: {
    premium: false,
  },
  notifications: {
    budgetOverrun: true,
    dailyReminder: false,
    dailyReminderTime: "21:00",
    weeklySummary: true,
    weeklySummaryDay: "Sun",
    creditCardReminder: false,
    creditCardReminderDaysBefore: 5,
  },
};

function safeParse(json: string | null): unknown {
  if (!json) return null;
  try {
    return JSON.parse(json);
  } catch {
    return null;
  }
}

export function loadAppSettings(): AppSettings {
  if (typeof window === "undefined") return defaultSettings;
  const raw = safeParse(localStorage.getItem(STORAGE_KEY));
  if (!raw || typeof raw !== "object") return defaultSettings;
  const obj = raw as Partial<AppSettings>;
  const security = (obj.security ?? {}) as Partial<AppSettings["security"]>;
  const account = (obj.account ?? {}) as Partial<AppSettings["account"]>;
  const notifications = (obj.notifications ?? {}) as Partial<AppSettings["notifications"]>;
  return {
    preferredCurrency: typeof obj.preferredCurrency === "string" ? obj.preferredCurrency : defaultSettings.preferredCurrency,
    theme: obj.theme === "dark" ? "dark" : "light",
    security: {
      twoFactorEnabled:
        typeof security.twoFactorEnabled === "boolean" ? security.twoFactorEnabled : defaultSettings.security.twoFactorEnabled,
      appLockEnabled: typeof security.appLockEnabled === "boolean" ? security.appLockEnabled : defaultSettings.security.appLockEnabled,
      appLockMethod: typeof security.appLockMethod === "string" ? security.appLockMethod : defaultSettings.security.appLockMethod,
    },
    account: {
      premium: typeof account.premium === "boolean" ? account.premium : defaultSettings.account.premium,
    },
    notifications: {
      budgetOverrun: typeof notifications.budgetOverrun === "boolean" ? notifications.budgetOverrun : defaultSettings.notifications.budgetOverrun,
      dailyReminder: typeof notifications.dailyReminder === "boolean" ? notifications.dailyReminder : defaultSettings.notifications.dailyReminder,
      dailyReminderTime:
        typeof notifications.dailyReminderTime === "string" ? notifications.dailyReminderTime : defaultSettings.notifications.dailyReminderTime,
      weeklySummary: typeof notifications.weeklySummary === "boolean" ? notifications.weeklySummary : defaultSettings.notifications.weeklySummary,
      weeklySummaryDay:
        typeof notifications.weeklySummaryDay === "string" ? notifications.weeklySummaryDay : defaultSettings.notifications.weeklySummaryDay,
      creditCardReminder:
        typeof notifications.creditCardReminder === "boolean"
          ? notifications.creditCardReminder
          : defaultSettings.notifications.creditCardReminder,
      creditCardReminderDaysBefore:
        typeof notifications.creditCardReminderDaysBefore === "number"
          ? notifications.creditCardReminderDaysBefore
          : defaultSettings.notifications.creditCardReminderDaysBefore,
    },
  };
}

export function saveAppSettings(next: AppSettings) {
  if (typeof window === "undefined") return;
  localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
}

export function applyThemeToDocument(theme: ThemeMode) {
  if (typeof document === "undefined") return;
  const root = document.documentElement;
  if (theme === "dark") root.classList.add("dark");
  else root.classList.remove("dark");
}

