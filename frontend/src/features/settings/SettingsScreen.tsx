"use client";

import {
  BellRing,
  ChevronLeft,
  ChevronRight,
  Database,
  ShieldCheck,
  SlidersHorizontal,
  Tag,
  UserRound,
} from "lucide-react";
import Link from "next/link";
import { useCallback, useMemo, useState } from "react";
import { useDevice } from "../../components/device-provider";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { buttonClassName } from "../../components/ui/button";
import { EmptyState } from "../../components/ui/empty-state";
import { SelectField } from "../../components/ui/field";
import { usePageHeader } from "../../hooks/use-page-header";
import type { Locale } from "../../i18n/translations";
import { extractErrorMessage } from "../../lib/api-error";
import { loadAppSettings, saveAppSettings, type AppSettings } from "../../lib/app-settings";
import { AccountSettingsPanel } from "./components/AccountSettingsPanel";
import { IncomeCategoriesPanel } from "./components/IncomeCategoriesPanel";
import { SecuritySettingsPanel } from "./components/SecuritySettingsPanel";
import {
  SettingsGroup,
  SettingsLayout,
  SettingsPaneHeader,
  SettingsRow,
  type SettingsNavGroup,
  type SettingsSectionId,
} from "./components/SettingsLayout";
import { useUpdateSettingsMutation, useUserSettings } from "./queries";

const currencyOptions = ["VND", "JPY", "USD"] as const;
const languageOptions: Array<{ id: Locale; label: string }> = [
  { id: "vi", label: "Tiếng Việt" },
  { id: "en", label: "English" },
  { id: "ja", label: "日本語" },
];

const validSections = new Set<SettingsSectionId>([
  "account",
  "preferences",
  "categories",
  "security",
  "notifications",
  "data",
]);

function readInitialSectionParam(): SettingsSectionId | null {
  if (typeof window === "undefined") return null;
  const raw = new URLSearchParams(window.location.search).get("section");
  if (raw && validSections.has(raw as SettingsSectionId)) {
    return raw as SettingsSectionId;
  }
  return null;
}

type SearchEntry = {
  id: string;
  section: SettingsSectionId;
  sectionLabel: string;
  title: string;
  description?: string;
};

/**
 * Notion-inspired two-pane Settings screen on desktop (left nav rail + flat right pane)
 * with inline controls, search filter, and integrated account/security/categories panels.
 */
export function SettingsScreen() {
  const device = useDevice();
  const { lang, setLang, t } = useI18n();
  const notification = useNotification();

  const { data: profile } = useUserSettings();
  const updateSettingsMutation = useUpdateSettingsMutation();

  const [settings, setSettingsState] = useState<AppSettings>(() => {
    const initial = loadAppSettings();
    saveAppSettings(initial);
    return initial;
  });
  const setSettings = (updater: AppSettings | ((curr: AppSettings) => AppSettings)) => {
    setSettingsState((curr) => {
      const next = typeof updater === "function" ? updater(curr) : updater;
      saveAppSettings(next);
      return next;
    });
  };

  const [baseCurrency, setBaseCurrency] = useState(settings.preferredCurrency);
  const [savingCurrency, setSavingCurrency] = useState(false);
  const [activeSection, setActiveSection] = useState<SettingsSectionId>(
    () => readInitialSectionParam() ?? "preferences",
  );
  const [mobileDetailOpen, setMobileDetailOpen] = useState<boolean>(() => readInitialSectionParam() !== null);
  const [searchQuery, setSearchQuery] = useState("");

  // Synchronize profile baseCurrency into local state when loaded (including cached mount).
  const [prevProfile, setPrevProfile] = useState<typeof profile>(undefined);
  if (profile !== prevProfile) {
    setPrevProfile(profile);
    if (profile?.baseCurrency) {
      setBaseCurrency(profile.baseCurrency);
      setSettings((curr) => ({ ...curr, preferredCurrency: profile.baseCurrency! }));
    }
  }

  const handleSelectSection = (section: SettingsSectionId) => {
    setActiveSection(section);
    setMobileDetailOpen(true);
    if (typeof window !== "undefined") {
      const url = new URL(window.location.href);
      url.searchParams.set("section", section);
      window.history.replaceState(null, "", url.pathname + url.search);
    }
  };

  const handleBackToMobileList = useCallback(() => {
    setMobileDetailOpen(false);
    if (typeof window !== "undefined") {
      const url = new URL(window.location.href);
      url.searchParams.delete("section");
      window.history.replaceState(null, "", url.pathname + url.search);
    }
  }, []);

  const sectionTitleMap: Record<SettingsSectionId, string> = {
    account: t("settingsPage.nav.account"),
    preferences: t("settingsPage.nav.preferences"),
    categories: t("settingsPage.nav.categories"),
    security: t("settingsPage.nav.security"),
    notifications: t("settingsPage.nav.notifications"),
    data: t("settingsPage.nav.data"),
  };

  const showMobileDetailHeader = device === "mobile" && mobileDetailOpen && !searchQuery.trim();

  usePageHeader(
    showMobileDetailHeader
      ? {
          title: sectionTitleMap[activeSection],
          centeredTitle: true,
          leading: (
            <button
              type="button"
              onClick={handleBackToMobileList}
              aria-label={t("nav.settings")}
              className="inline-flex h-9 w-9 items-center justify-center rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs transition active:scale-95 active:bg-[var(--color-surface-muted)]"
            >
              <ChevronLeft className="h-5 w-5" aria-hidden="true" />
            </button>
          ),
        }
      : {
          title: t("nav.settings"),
        },
    [activeSection, handleBackToMobileList, showMobileDetailHeader, t],
  );

  const saveBaseCurrency = async (currency: string) => {
    if (currency === baseCurrency || savingCurrency) return;
    setSavingCurrency(true);
    try {
      await updateSettingsMutation.mutateAsync({ baseCurrency: currency });
      setBaseCurrency(currency);
      setSettings((current) => ({ ...current, preferredCurrency: currency }));
      notification.success(t("settingsPage.currencySaved"));
    } catch (reason: unknown) {
      notification.error(extractErrorMessage(reason, t) || t("settingsPage.currencyError"));
    } finally {
      setSavingCurrency(false);
    }
  };

  const handleLanguageChange = (nextLang: Locale) => {
    if (nextLang === lang) return;
    setLang(nextLang);
    notification.success(t("settingsPage.languageSaved"));
  };

  const currentLanguageLabel = languageOptions.find((option) => option.id === lang)?.label ?? "English";
  const accountLabel = profile?.name?.trim() || t("settingsPage.nav.account");
  const accountInitial = profile?.name?.trim() ? profile.name.trim().charAt(0).toUpperCase() : null;

  const navGroups: SettingsNavGroup[] = useMemo(
    () => [
      {
        id: "account",
        label: t("settingsPage.groups.account"),
        items: [
          {
            id: "account",
            label: accountLabel,
            subtitle: profile?.email || t("settingsPage.profileDescription"),
            isAccountCard: true,
            icon: accountInitial ? (
              <span className="inline-flex h-full w-full items-center justify-center rounded-full bg-[var(--color-primary-800)] text-[11px] font-bold text-[var(--color-text-inverse)] lg:h-5 lg:w-5">
                {accountInitial}
              </span>
            ) : (
              <UserRound className="h-4 w-4" aria-hidden="true" />
            ),
          },
          {
            id: "security",
            label: t("settingsPage.nav.security"),
            icon: <ShieldCheck className="h-4 w-4" aria-hidden="true" />,
          },
        ],
      },
      {
        id: "workspace",
        label: t("settingsPage.groups.workspace"),
        items: [
          {
            id: "preferences",
            label: t("settingsPage.nav.preferences"),
            valueSummary: `${baseCurrency} · ${currentLanguageLabel}`,
            icon: <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />,
          },
          {
            id: "categories",
            label: t("settingsPage.nav.categories"),
            icon: <Tag className="h-4 w-4" aria-hidden="true" />,
          },
        ],
      },
      {
        id: "more",
        label: t("settingsPage.groups.more"),
        items: [
          {
            id: "notifications",
            label: t("settingsPage.nav.notifications"),
            icon: <BellRing className="h-4 w-4" aria-hidden="true" />,
          },
          {
            id: "data",
            label: t("settingsPage.nav.data"),
            icon: <Database className="h-4 w-4" aria-hidden="true" />,
          },
        ],
      },
    ],
    [accountInitial, accountLabel, baseCurrency, currentLanguageLabel, profile?.email, t],
  );

  const searchEntries: SearchEntry[] = useMemo(
    () => [
      {
        id: "baseCurrency",
        section: "preferences",
        sectionLabel: t("settingsPage.nav.preferences"),
        title: t("settingsPage.baseCurrency"),
        description: t("settingsPage.currencyDescription"),
      },
      {
        id: "language",
        section: "preferences",
        sectionLabel: t("settingsPage.nav.preferences"),
        title: t("settingsPage.language"),
        description: t("settingsPage.languageDescription"),
      },
      {
        id: "profile",
        section: "account",
        sectionLabel: t("settingsPage.nav.account"),
        title: t("settingsPage.profileTitle"),
        description: t("settingsPage.profileDescription"),
      },
      {
        id: "password",
        section: "security",
        sectionLabel: t("settingsPage.nav.security"),
        title: t("settingsPage.changePassword"),
        description: t("settingsPage.descriptions.security"),
      },
      {
        id: "sessions",
        section: "security",
        sectionLabel: t("settingsPage.nav.security"),
        title: t("browserSessions.title"),
      },
      {
        id: "categories",
        section: "categories",
        sectionLabel: t("settingsPage.nav.categories"),
        title: t("settingsPage.nav.categories"),
        description: t("settingsPage.descriptions.categories"),
      },
      {
        id: "notifications",
        section: "notifications",
        sectionLabel: t("settingsPage.nav.notifications"),
        title: t("settingsPage.budgetAlerts"),
        description: t("settingsPage.budgetAlertsDescription"),
      },
      {
        id: "backup",
        section: "data",
        sectionLabel: t("settingsPage.nav.data"),
        title: t("settingsPage.backupTools"),
        description: t("settingsPage.backupToolsDescription"),
      },
      {
        id: "export",
        section: "data",
        sectionLabel: t("settingsPage.nav.data"),
        title: t("settingsPage.exportTools"),
        description: t("settingsPage.exportToolsDescription"),
      },
      {
        id: "version",
        section: "data",
        sectionLabel: t("settingsPage.nav.data"),
        title: t("settingsPage.version"),
        description: "Kakeibo v2.0",
      },
    ],
    [t],
  );

  const normalizedQuery = searchQuery.trim().toLowerCase();
  const filteredEntries = useMemo(() => {
    if (!normalizedQuery) return [];
    return searchEntries.filter((entry) => {
      const haystack = `${entry.title} ${entry.description ?? ""} ${entry.sectionLabel}`.toLowerCase();
      return haystack.includes(normalizedQuery);
    });
  }, [normalizedQuery, searchEntries]);

  const comingSoonLabel = t("settingsPage.comingSoonBadge");

  const renderContent = () => {
    if (normalizedQuery) {
      return (
        <div>
          <SettingsPaneHeader
            title={t("settingsPage.searchPlaceholder")}
            description={`“${searchQuery.trim()}”`}
          />
          <SettingsGroup>
            {filteredEntries.length === 0 ? (
              <EmptyState
                variant="compact"
                title={t("settingsPage.searchEmpty")}
                className="rounded-[12px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)]/60"
              />
            ) : (
              <ul className="divide-y divide-[var(--color-border-subtle)] border-y border-[var(--color-border-subtle)]">
                {filteredEntries.map((entry) => (
                  <li key={entry.id}>
                    <button
                      type="button"
                      onClick={() => {
                        setSearchQuery("");
                        handleSelectSection(entry.section);
                      }}
                      className="flex w-full items-center justify-between gap-4 py-3 text-left transition hover:bg-[var(--color-surface-muted)]/50"
                    >
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-[var(--color-text-strong)]">{entry.title}</p>
                        {entry.description ? (
                          <p className="mt-0.5 text-xs text-[var(--color-text-muted)]">{entry.description}</p>
                        ) : null}
                      </div>
                      <span className="inline-flex shrink-0 items-center gap-1 text-xs font-medium text-[var(--color-text-muted)]">
                        {entry.sectionLabel}
                        <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </SettingsGroup>
        </div>
      );
    }

    if (activeSection === "account") {
      return <AccountSettingsPanel profile={profile} />;
    }

    if (activeSection === "security") {
      return <SecuritySettingsPanel profile={profile} />;
    }

    if (activeSection === "categories") {
      return <IncomeCategoriesPanel />;
    }

    if (activeSection === "notifications") {
      return (
        <div>
          <SettingsPaneHeader
            title={t("settingsPage.nav.notifications")}
            description={t("settingsPage.descriptions.notifications")}
          />
          <SettingsGroup title={t("settingsPage.sections.notifications")}>
            <SettingsRow
              title={t("settingsPage.budgetAlerts")}
              description={t("settingsPage.budgetAlertsDescription")}
              comingSoon
              comingSoonLabel={comingSoonLabel}
            />
            <SettingsRow
              title={t("settingsPage.dailyReminder")}
              comingSoon
              comingSoonLabel={comingSoonLabel}
            />
            <SettingsRow
              title={t("settingsPage.weeklySummary")}
              comingSoon
              comingSoonLabel={comingSoonLabel}
            />
            <SettingsRow
              title={t("settingsPage.cardReminder")}
              comingSoon
              comingSoonLabel={comingSoonLabel}
            />
          </SettingsGroup>
        </div>
      );
    }

    if (activeSection === "data") {
      return (
        <div>
          <SettingsPaneHeader
            title={t("settingsPage.nav.data")}
            description={t("settingsPage.descriptions.data")}
          />
          <SettingsGroup title={t("settingsPage.sections.dataAccount")}>
            <SettingsRow
              title={t("settingsPage.backupTools")}
              description={t("settingsPage.backupToolsDescription")}
              control={
                <Link href="/tools/backup" className={buttonClassName({ variant: "secondary", size: "sm" })}>
                  {t("settingsPage.openTool")}
                </Link>
              }
            />
            <SettingsRow
              title={t("settingsPage.exportTools")}
              description={t("settingsPage.exportToolsDescription")}
              control={
                <Link href="/tools/export" className={buttonClassName({ variant: "secondary", size: "sm" })}>
                  {t("settingsPage.openTool")}
                </Link>
              }
            />
            <SettingsRow title={t("settingsPage.premium")} comingSoon comingSoonLabel={comingSoonLabel} />
            <SettingsRow title={t("settingsPage.exportData")} comingSoon comingSoonLabel={comingSoonLabel} />
            <SettingsRow
              title={t("settingsPage.deleteAccount")}
              description={t("settingsPage.deleteAccountDescription")}
              comingSoon
              comingSoonLabel={comingSoonLabel}
              danger
            />
          </SettingsGroup>

          <SettingsGroup title={t("settingsPage.sections.information")}>
            <SettingsRow
              title={t("settingsPage.version")}
              control={
                <span className="text-sm font-medium text-[var(--color-text-muted)]">Kakeibo v2.0</span>
              }
            />
            <SettingsRow title={t("settingsPage.terms")} comingSoon comingSoonLabel={comingSoonLabel} />
            <SettingsRow title={t("settingsPage.privacy")} comingSoon comingSoonLabel={comingSoonLabel} />
          </SettingsGroup>
        </div>
      );
    }

    // Default section: preferences
    return (
      <div>
        <SettingsPaneHeader
          title={t("settingsPage.nav.preferences")}
          description={t("settingsPage.descriptions.preferences")}
        />
        <SettingsGroup>
          <SettingsRow
            title={t("settingsPage.baseCurrency")}
            description={t("settingsPage.currencyDescription")}
            control={
              <SelectField
                size="sm"
                aria-label={t("settingsPage.baseCurrency")}
                value={baseCurrency}
                disabled={savingCurrency}
                onChange={(event) => void saveBaseCurrency(event.target.value)}
                wrapperClassName="w-full sm:w-auto sm:min-w-[148px]"
              >
                {currencyOptions.map((currency) => (
                  <option key={currency} value={currency}>
                    {currency}
                  </option>
                ))}
              </SelectField>
            }
          />
          <SettingsRow
            title={t("settingsPage.language")}
            description={t("settingsPage.languageDescription")}
            control={
              <SelectField
                size="sm"
                aria-label={t("settingsPage.language")}
                value={lang}
                onChange={(event) => handleLanguageChange(event.target.value as Locale)}
                wrapperClassName="w-full sm:w-auto sm:min-w-[148px]"
              >
                {languageOptions.map((option) => (
                  <option key={option.id} value={option.id}>
                    {option.label}
                  </option>
                ))}
              </SelectField>
            }
          />
        </SettingsGroup>
      </div>
    );
  };

  return (
    <SettingsLayout
      groups={navGroups}
      activeSection={activeSection}
      mobileDetailOpen={mobileDetailOpen}
      onSelectSection={handleSelectSection}
      searchQuery={searchQuery}
      onSearchChange={setSearchQuery}
      searchPlaceholder={t("settingsPage.searchPlaceholder")}
      navAriaLabel={t("nav.settings")}
    >
      {renderContent()}
    </SettingsLayout>
  );
}
