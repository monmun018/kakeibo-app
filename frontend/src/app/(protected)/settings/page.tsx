"use client";

import { Dialog, Transition } from "@headlessui/react";
import Link from "next/link";
import { Fragment, ReactNode, useEffect, useState } from "react";
import {
  BellRing,
  CalendarDays,
  ChevronRight,
  Coins,
  Download,
  FileText,
  Globe,
  KeyRound,
  LockKeyhole,
  Moon,
  ShieldCheck,
  Sparkles,
  Trash2,
  UserRound,
} from "lucide-react";
import { Button } from "../../../components/button";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { Surface } from "../../../components/ui/surface";
import { ToggleSwitch } from "../../../components/ui/toggle-switch";
import { extractErrorMessage } from "../../../lib/api-error";
import { applyThemeToDocument, loadAppSettings, saveAppSettings, type AppSettings } from "../../../lib/app-settings";
import { localizedBffFetch } from "../../../lib/bff-fetch";
import type { Locale } from "../../../i18n/translations";

const currencyOptions = ["VND", "JPY", "USD"];
const languageOptions: Array<{ id: Locale; label: string }> = [
  { id: "vi", label: "Tiếng Việt" },
  { id: "en", label: "English" },
  { id: "ja", label: "日本語" },
];

type SettingRowProps = {
  icon: ReactNode;
  title: string;
  subtitle?: string;
  href?: string;
  onClick?: () => void;
  trailing?: ReactNode;
  comingSoon?: boolean;
  danger?: boolean;
};

function SettingRow({ icon, title, subtitle, href, onClick, trailing, comingSoon = false, danger = false }: SettingRowProps) {
  const content = (
    <>
      <span className={`inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px] ${danger ? "bg-[var(--color-error-50)] text-[var(--color-error-800)]" : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"}`}>{icon}</span>
      <span className="min-w-0 flex-1">
        <span className={`title-sm block ${danger ? "text-[var(--color-error-900)]" : "text-[var(--color-text-strong)]"}`}>{title}</span>
        {subtitle ? <span className="body-sm mt-1 block text-[var(--color-text-muted)]">{subtitle}</span> : null}
      </span>
      {comingSoon ? <span className="label-sm shrink-0 rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-2.5 py-1 text-[var(--color-text-muted)]">Coming soon</span> : trailing}
      {(href || onClick) && !trailing ? <ChevronRight className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" aria-hidden="true" /> : null}
    </>
  );
  const classes = "flex min-h-[68px] w-full items-center gap-3 px-4 py-3 text-left";

  if (comingSoon) {
    return <div data-setting-state="coming-soon" aria-disabled="true" className={`${classes} cursor-not-allowed opacity-70`}>{content}</div>;
  }
  if (href) return <Link href={href} className={`${classes} transition hover:bg-[var(--color-surface-muted)]`}>{content}</Link>;
  if (onClick) return <button type="button" onClick={onClick} className={`${classes} transition hover:bg-[var(--color-surface-muted)]`}>{content}</button>;
  return <div className={classes}>{content}</div>;
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h2 className="eyebrow-label px-1 text-[var(--color-text-muted)]">{title}</h2>
      <Surface padding="none" className="mt-2 overflow-hidden"><div className="divide-y divide-[var(--color-border-subtle)]">{children}</div></Surface>
    </section>
  );
}

export default function SettingsPage() {
  const { lang, setLang, t } = useI18n();
  const notification = useNotification();
  const [settings, setSettings] = useState<AppSettings>(() => loadAppSettings());
  const [baseCurrency, setBaseCurrency] = useState(settings.preferredCurrency);
  const [currencyOpen, setCurrencyOpen] = useState(false);
  const [languageOpen, setLanguageOpen] = useState(false);
  const [savingCurrency, setSavingCurrency] = useState(false);

  useEffect(() => {
    applyThemeToDocument(settings.theme);
    saveAppSettings(settings);
  }, [settings]);

  useEffect(() => {
    let active = true;
    localizedBffFetch(t, "/api/bff/users/me")
      .then(async (response) => response.ok ? response.json() : null)
      .then((profile: { baseCurrency?: string | null } | null) => {
        const currency = profile?.baseCurrency?.trim().toUpperCase();
        if (!active || !currency) return;
        setBaseCurrency(currency);
        setSettings((current) => ({ ...current, preferredCurrency: currency }));
      })
      .catch(() => undefined);
    return () => { active = false; };
  }, [t]);

  const saveBaseCurrency = async (currency: string) => {
    setSavingCurrency(true);
    try {
      const response = await localizedBffFetch(t, "/api/bff/users/me", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ baseCurrency: currency }),
      });
      if (!response.ok) throw new Error(extractErrorMessage(await response.json().catch(() => null), t));
      setBaseCurrency(currency);
      setSettings((current) => ({ ...current, preferredCurrency: currency }));
      setCurrencyOpen(false);
      notification.success(t("settingsPage.currencySaved"));
    } catch (reason) {
      notification.error(reason instanceof Error ? reason.message : t("settingsPage.currencyError"));
    } finally {
      setSavingCurrency(false);
    }
  };

  const currentLanguage = languageOptions.find((option) => option.id === lang)?.label || "English";
  const iconClass = "h-4 w-4";

  return (
    <ProtectedShell title={t("nav.settings")} hideContentHeader>
      <div className="mx-auto w-full max-w-[720px] space-y-6">
        <header><h1 className="display-sm text-[var(--color-text-strong)]">{t("settingsPage.title")}</h1><p className="body-md mt-1 text-[var(--color-text-muted)]">{t("settingsPage.description")}</p></header>

        <Surface padding="lg" className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-3"><span className="inline-flex h-12 w-12 items-center justify-center rounded-full bg-[var(--color-primary-50)] text-[var(--color-primary-800)]"><UserRound aria-hidden="true" /></span><div><h2 className="headline-sm text-[var(--color-text-strong)]">{t("settingsPage.profileTitle")}</h2><p className="body-sm mt-1 text-[var(--color-text-muted)]">{t("settingsPage.profileDescription")}</p></div></div>
          <Link href="/profile" className="label-lg inline-flex h-10 items-center justify-center rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 text-[var(--color-text-strong)] shadow-[var(--shadow-button-secondary)]">{t("settingsPage.manageProfile")}</Link>
        </Surface>

        <Section title={t("settingsPage.sections.preferences")}>
          <SettingRow icon={<Coins className={iconClass} />} title={t("settingsPage.baseCurrency")} subtitle={baseCurrency} onClick={() => setCurrencyOpen(true)} />
          <SettingRow icon={<Globe className={iconClass} />} title={t("settingsPage.language")} subtitle={currentLanguage} onClick={() => setLanguageOpen(true)} />
          <SettingRow icon={<Moon className={iconClass} />} title={t("settingsPage.darkTheme")} subtitle={t("settingsPage.savedOnDevice")} trailing={<ToggleSwitch checked={settings.theme === "dark"} onChange={(checked) => setSettings((current) => ({ ...current, theme: checked ? "dark" : "light" }))} aria-label={t("settingsPage.darkTheme")} />} />
        </Section>

        <Section title={t("settingsPage.sections.notifications")}>
          <SettingRow icon={<BellRing className={iconClass} />} title={t("settingsPage.budgetAlerts")} subtitle={t("settingsPage.budgetAlertsDescription")} comingSoon />
          <SettingRow icon={<CalendarDays className={iconClass} />} title={t("settingsPage.dailyReminder")} comingSoon />
          <SettingRow icon={<CalendarDays className={iconClass} />} title={t("settingsPage.weeklySummary")} comingSoon />
          <SettingRow icon={<BellRing className={iconClass} />} title={t("settingsPage.cardReminder")} comingSoon />
        </Section>

        <Section title={t("settingsPage.sections.security")}>
          <SettingRow icon={<KeyRound className={iconClass} />} title={t("settingsPage.changePassword")} subtitle={t("settingsPage.changePasswordDescription")} href="/profile" />
          <SettingRow icon={<ShieldCheck className={iconClass} />} title={t("settingsPage.twoFactor")} comingSoon />
          <SettingRow icon={<LockKeyhole className={iconClass} />} title={t("settingsPage.appLock")} comingSoon />
        </Section>

        <Section title={t("settingsPage.sections.dataAccount")}>
          <SettingRow icon={<Sparkles className={iconClass} />} title={t("settingsPage.premium")} comingSoon />
          <SettingRow icon={<Download className={iconClass} />} title={t("settingsPage.exportData")} comingSoon />
          <SettingRow icon={<Trash2 className={iconClass} />} title={t("settingsPage.deleteAccount")} subtitle={t("settingsPage.deleteAccountDescription")} comingSoon danger />
        </Section>

        <Section title={t("settingsPage.sections.information")}>
          <SettingRow icon={<FileText className={iconClass} />} title={t("settingsPage.version")} subtitle="Kakeibo v1.0.0" />
          <SettingRow icon={<FileText className={iconClass} />} title={t("settingsPage.terms")} comingSoon />
          <SettingRow icon={<ShieldCheck className={iconClass} />} title={t("settingsPage.privacy")} comingSoon />
        </Section>
      </div>

      <ChoiceDialog open={currencyOpen} onClose={() => setCurrencyOpen(false)} title={t("settingsPage.baseCurrency")} description={t("settingsPage.currencyDescription")}>
        {currencyOptions.map((currency) => <Button key={currency} variant={currency === baseCurrency ? "primary" : "secondary"} disabled={savingCurrency} onClick={() => void saveBaseCurrency(currency)} fullWidth>{currency}</Button>)}
      </ChoiceDialog>
      <ChoiceDialog open={languageOpen} onClose={() => setLanguageOpen(false)} title={t("settingsPage.language")} description={t("settingsPage.languageDescription")}>
        {languageOptions.map((option) => <Button key={option.id} variant={option.id === lang ? "primary" : "secondary"} onClick={() => { setLang(option.id); setLanguageOpen(false); notification.success(t("settingsPage.languageSaved")); }} fullWidth>{option.label}</Button>)}
      </ChoiceDialog>
    </ProtectedShell>
  );
}

function ChoiceDialog({ open, onClose, title, description, children }: { open: boolean; onClose: () => void; title: string; description: string; children: ReactNode }) {
  return <Transition show={open} as={Fragment}><Dialog onClose={onClose} className="relative z-50"><Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0"><div className="fixed inset-0 bg-black/40" aria-hidden="true" /></Transition.Child><div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center"><Transition.Child as={Fragment} enter="transition duration-200" enterFrom="translate-y-2 opacity-0" enterTo="translate-y-0 opacity-100" leave="transition duration-150" leaveFrom="translate-y-0 opacity-100" leaveTo="translate-y-2 opacity-0"><Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]"><Dialog.Title className="headline-sm text-[var(--color-text-strong)]">{title}</Dialog.Title><Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">{description}</Dialog.Description><div className="mt-5 grid gap-2">{children}</div><div className="mt-4 flex justify-end"><Button variant="ghost" onClick={onClose}>{"Close"}</Button></div></Dialog.Panel></Transition.Child></div></Dialog></Transition>;
}
