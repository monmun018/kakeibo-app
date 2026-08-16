"use client";

import { Dialog, Transition } from "@headlessui/react";
import Link from "next/link";
import { Fragment, FormEvent, ReactNode, useEffect, useState, useCallback } from "react";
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
  Pencil,
  ShieldCheck,
  Sparkles,
  Tag,
  Trash2,
  UserRound,
} from "lucide-react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { CompactHeader } from "../../components/ui/page-header";
import { Surface } from "../../components/ui/surface";
import { ToggleSwitch } from "../../components/ui/toggle-switch";
import { getCategoryIcon } from "../../lib/category-icons";
import { extractErrorMessage } from "../../lib/api-error";
import { applyThemeToDocument, loadAppSettings, saveAppSettings, type AppSettings } from "../../lib/app-settings";
import type { Locale } from "../../i18n/translations";
import {
  getProfile,
  updateProfile,
  updatePassword,
  updateBaseCurrency,
} from "./api";
import type { Profile } from "./model";
import {
  listCategories,
  createCategory,
  updateCategory,
  deleteCategory,
  type Category,
} from "../categories";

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

function SettingRow({
  icon,
  title,
  subtitle,
  href,
  onClick,
  trailing,
  comingSoon = false,
  danger = false,
}: SettingRowProps) {
  const content = (
    <>
      <span
        className={`inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-[10px] ${
          danger
            ? "bg-[var(--color-error-50)] text-[var(--color-error-800)]"
            : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
        }`}
      >
        {icon}
      </span>
      <span className="min-w-0 flex-1">
        <span className={`block text-sm font-semibold ${danger ? "text-[var(--color-error-900)]" : "text-[var(--color-text-strong)]"}`}>
          {title}
        </span>
        {subtitle ? <span className="mt-0.5 block text-xs text-[var(--color-text-muted)]">{subtitle}</span> : null}
      </span>
      {comingSoon ? (
        <span className="shrink-0 rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-2.5 py-0.5 text-xs text-[var(--color-text-muted)]">
          Coming soon
        </span>
      ) : (
        trailing
      )}
      {(href || onClick) && !trailing && !comingSoon ? (
        <ChevronRight className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" aria-hidden="true" />
      ) : null}
    </>
  );
  const classes = "flex min-h-[56px] w-full items-center gap-3 px-4 py-3 text-left transition";

  if (comingSoon) {
    return (
      <div data-setting-state="coming-soon" aria-disabled="true" className={`${classes} cursor-not-allowed opacity-60`}>
        {content}
      </div>
    );
  }
  if (href) {
    return (
      <Link href={href} className={`${classes} hover:bg-[var(--color-surface-muted)]`}>
        {content}
      </Link>
    );
  }
  if (onClick) {
    return (
      <button type="button" onClick={onClick} className={`${classes} hover:bg-[var(--color-surface-muted)]`}>
        {content}
      </button>
    );
  }
  return <div className={classes}>{content}</div>;
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="space-y-1.5">
      <h2 className="px-1 text-xs font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">{title}</h2>
      <Surface padding="none" className="overflow-hidden">
        <div className="divide-y divide-[var(--color-border-subtle)]">{children}</div>
      </Surface>
    </section>
  );
}

export function SettingsScreen() {
  const { lang, setLang, t } = useI18n();
  const notification = useNotification();
  const [settings, setSettings] = useState<AppSettings>(() => loadAppSettings());
  const [baseCurrency, setBaseCurrency] = useState(settings.preferredCurrency);
  const [currencyOpen, setCurrencyOpen] = useState(false);
  const [languageOpen, setLanguageOpen] = useState(false);
  const [savingCurrency, setSavingCurrency] = useState(false);

  // Profile state
  const [profile, setProfile] = useState<Profile | null>(null);
  const [editingProfile, setEditingProfile] = useState(false);
  const [nameInput, setNameInput] = useState("");
  const [savingProfile, setSavingProfile] = useState(false);

  // Password state
  const [pwdForm, setPwdForm] = useState({ currentPassword: "", newPassword: "" });
  const [savingPassword, setSavingPassword] = useState(false);

  // Income Categories state
  const [showIncomeModal, setShowIncomeModal] = useState(false);
  const [incomeCategories, setIncomeCategories] = useState<Category[]>([]);
  const [loadingIncome, setLoadingIncome] = useState(false);
  const [editingIncomeCat, setEditingIncomeCat] = useState<Category | null>(null);
  const [incomeCatName, setIncomeCatName] = useState("");
  const [incomeCatIcon, setIncomeCatIcon] = useState("dots");

  useEffect(() => {
    applyThemeToDocument(settings.theme);
    saveAppSettings(settings);
  }, [settings]);

  const loadUserProfile = useCallback(async () => {
    try {
      const res = await getProfile();
      setProfile(res);
      setNameInput(res.name || "");
      if (res.baseCurrency) {
        setBaseCurrency(res.baseCurrency);
        setSettings((curr) => ({ ...curr, preferredCurrency: res.baseCurrency! }));
      }
    } catch {
      // Best effort
    }
  }, []);

  useEffect(() => {
    loadUserProfile();
  }, [loadUserProfile]);

  const saveBaseCurrency = async (currency: string) => {
    setSavingCurrency(true);
    try {
      await updateBaseCurrency({ baseCurrency: currency });
      setBaseCurrency(currency);
      setSettings((current) => ({ ...current, preferredCurrency: currency }));
      setCurrencyOpen(false);
      notification.success(t("settingsPage.currencySaved"));
    } catch (reason) {
      notification.error(extractErrorMessage(reason, t) || t("settingsPage.currencyError"));
    } finally {
      setSavingCurrency(false);
    }
  };

  const handleProfileSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSavingProfile(true);
    try {
      const res = await updateProfile({ name: nameInput.trim() });
      setProfile(res);
      setEditingProfile(false);
      notification.success(t("profile.status.profileUpdated"));
    } catch (err: any) {
      notification.error(extractErrorMessage(err, t) || t("profile.errors.updateProfile"));
    } finally {
      setSavingProfile(false);
    }
  };

  const handlePasswordSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSavingPassword(true);
    try {
      await updatePassword({
        currentPassword: pwdForm.currentPassword,
        newPassword: pwdForm.newPassword,
      });
      notification.success(t("profile.status.passwordUpdated"));
      setPwdForm({ currentPassword: "", newPassword: "" });
    } catch (err: any) {
      notification.error(extractErrorMessage(err, t) || t("profile.errors.updatePassword"));
    } finally {
      setSavingPassword(false);
    }
  };

  const loadIncomeCategories = async () => {
    setLoadingIncome(true);
    try {
      const all = await listCategories();
      setIncomeCategories(all.filter((c) => c.type === "income"));
    } catch {
      // Best effort
    } finally {
      setLoadingIncome(false);
    }
  };

  const openIncomeCategories = () => {
    setShowIncomeModal(true);
    loadIncomeCategories();
  };

  const handleSaveIncomeCat = async (e: FormEvent) => {
    e.preventDefault();
    if (!incomeCatName.trim()) return;
    try {
      if (editingIncomeCat) {
        await updateCategory(editingIncomeCat.id, {
          name: incomeCatName.trim(),
          type: "income",
          icon: incomeCatIcon,
        });
        notification.success(t("categoriesPage.status.updated"));
      } else {
        await createCategory({
          name: incomeCatName.trim(),
          type: "income",
          icon: incomeCatIcon,
          color: "#10b981",
        });
        notification.success(t("categoriesPage.status.created"));
      }
      setEditingIncomeCat(null);
      setIncomeCatName("");
      await loadIncomeCategories();
    } catch (err: any) {
      notification.error(extractErrorMessage(err, t) || t("categoriesPage.errors.save"));
    }
  };

  const handleDeleteIncomeCat = async (cat: Category) => {
    if (!confirm(t("categoriesPage.confirmDelete").replace("%s", cat.name))) return;
    try {
      await deleteCategory(cat.id);
      await loadIncomeCategories();
      notification.success(t("categoriesPage.status.deleted"));
    } catch (err: any) {
      notification.error(extractErrorMessage(err, t) || t("categoriesPage.errors.delete"));
    }
  };

  const currentLanguage = languageOptions.find((option) => option.id === lang)?.label || "English";
  const iconClass = "h-4 w-4";
  const heroName = profile?.name?.trim() || nameInput.trim() || "User";
  const heroEmail = profile?.email || "—";

  return (
    <ProtectedShell title={t("nav.settings")} hideContentHeader>
      <div className="mx-auto w-full max-w-2xl space-y-6">
        <CompactHeader title={t("settingsPage.title")} />

        {/* Profile Card */}
        <Surface padding="none" className="overflow-hidden">
          <div className="flex items-center justify-between p-5">
            <div className="flex items-center gap-3.5">
              <span className="inline-flex h-12 w-12 items-center justify-center rounded-full bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-lg font-bold text-white shadow-xs">
                <UserRound className="h-6 w-6" aria-hidden="true" />
              </span>
              <div>
                <h2 className="text-base font-bold text-[var(--color-text-strong)]">{t("settingsPage.profileTitle")}</h2>
                <p className="text-xs text-[var(--color-text-muted)]">{t("settingsPage.profileDescription")}</p>
              </div>
            </div>
            <Link
              href="/profile"
              className="inline-flex h-8 items-center gap-1.5 rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-xs font-semibold text-[var(--color-text-strong)] shadow-xs transition hover:bg-[var(--color-surface-muted)]"
            >
              {t("settingsPage.manageProfile")}
            </Link>
          </div>

          {editingProfile && (
            <form onSubmit={handleProfileSubmit} className="border-t border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-5">
              <label className="block">
                <span className="text-xs font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                  {t("profile.displayName")}
                </span>
                <input
                  type="text"
                  required
                  value={nameInput}
                  onChange={(e) => setNameInput(e.target.value)}
                  placeholder={t("profile.displayNamePlaceholder")}
                  className="mt-1 h-9 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-sm text-[var(--color-text-strong)] outline-none focus:border-[var(--color-primary-400)]"
                />
              </label>
              <div className="mt-3 flex justify-end gap-2">
                <Button type="button" variant="secondary" size="sm" onClick={() => setEditingProfile(false)}>
                  {t("common.cancel")}
                </Button>
                <Button type="submit" variant="primary" size="sm" loading={savingProfile}>
                  {t("common.save")}
                </Button>
              </div>
            </form>
          )}
        </Surface>

        {/* Preferences Section */}
        <Section title={t("settingsPage.sections.preferences")}>
          <SettingRow
            icon={<Coins className={iconClass} />}
            title={t("settingsPage.baseCurrency")}
            subtitle={baseCurrency}
            onClick={() => setCurrencyOpen(true)}
          />
          <SettingRow
            icon={<Globe className={iconClass} />}
            title={t("settingsPage.language")}
            subtitle={currentLanguage}
            onClick={() => setLanguageOpen(true)}
          />
          <SettingRow
            icon={<Moon className={iconClass} />}
            title={t("settingsPage.darkTheme")}
            subtitle={t("settingsPage.savedOnDevice")}
            trailing={
              <ToggleSwitch
                checked={settings.theme === "dark"}
                onChange={(checked) => setSettings((current) => ({ ...current, theme: checked ? "dark" : "light" }))}
                aria-label={t("settingsPage.darkTheme")}
              />
            }
          />
        </Section>

        {/* Categories Management Section */}
        <Section title={t("nav.categories")}>
          <SettingRow
            icon={<Tag className={iconClass} />}
            title={t("categoriesPage.incomeSection") || "Income categories"}
            subtitle={t("categoriesPage.description") || "Manage income types"}
            onClick={openIncomeCategories}
          />
        </Section>

        {/* Notifications Section */}
        <Section title={t("settingsPage.sections.notifications")}>
          <SettingRow icon={<BellRing className={iconClass} />} title={t("settingsPage.budgetAlerts")} subtitle={t("settingsPage.budgetAlertsDescription")} comingSoon />
          <SettingRow icon={<CalendarDays className={iconClass} />} title={t("settingsPage.dailyReminder")} comingSoon />
          <SettingRow icon={<CalendarDays className={iconClass} />} title={t("settingsPage.weeklySummary")} comingSoon />
          <SettingRow icon={<BellRing className={iconClass} />} title={t("settingsPage.cardReminder")} comingSoon />
        </Section>

        {/* Security Section */}
        <Section title={t("settingsPage.sections.security")}>
          <SettingRow
            icon={<KeyRound className={iconClass} />}
            title={t("settingsPage.changePassword")}
            subtitle={t("settingsPage.changePasswordDescription")}
            href="/profile"
          />
          <SettingRow icon={<ShieldCheck className={iconClass} />} title={t("settingsPage.twoFactor")} comingSoon />
          <SettingRow icon={<LockKeyhole className={iconClass} />} title={t("settingsPage.appLock")} comingSoon />
        </Section>

        {/* Data & Account Section */}
        <Section title={t("settingsPage.sections.dataAccount")}>
          <SettingRow icon={<Sparkles className={iconClass} />} title={t("settingsPage.premium")} comingSoon />
          <SettingRow icon={<Download className={iconClass} />} title={t("settingsPage.exportData")} comingSoon />
          <SettingRow icon={<Trash2 className={iconClass} />} title={t("settingsPage.deleteAccount")} subtitle={t("settingsPage.deleteAccountDescription")} comingSoon danger />
        </Section>

        {/* Information */}
        <Section title={t("settingsPage.sections.information")}>
          <SettingRow icon={<FileText className={iconClass} />} title={t("settingsPage.version")} subtitle="Kakeibo v2.0" />
          <SettingRow icon={<FileText className={iconClass} />} title={t("settingsPage.terms")} comingSoon />
          <SettingRow icon={<ShieldCheck className={iconClass} />} title={t("settingsPage.privacy")} comingSoon />
        </Section>
      </div>

      {/* Currency Modal */}
      <ChoiceDialog
        open={currencyOpen}
        onClose={() => setCurrencyOpen(false)}
        title={t("settingsPage.baseCurrency")}
        description={t("settingsPage.currencyDescription")}
      >
        {currencyOptions.map((currency) => (
          <Button
            key={currency}
            variant={currency === baseCurrency ? "primary" : "secondary"}
            disabled={savingCurrency}
            onClick={() => void saveBaseCurrency(currency)}
            fullWidth
          >
            {currency}
          </Button>
        ))}
      </ChoiceDialog>

      {/* Language Modal */}
      <ChoiceDialog
        open={languageOpen}
        onClose={() => setLanguageOpen(false)}
        title={t("settingsPage.language")}
        description={t("settingsPage.languageDescription")}
      >
        {languageOptions.map((option) => (
          <Button
            key={option.id}
            variant={option.id === lang ? "primary" : "secondary"}
            onClick={() => {
              setLang(option.id);
              setLanguageOpen(false);
              notification.success(t("settingsPage.languageSaved"));
            }}
            fullWidth
          >
            {option.label}
          </Button>
        ))}
      </ChoiceDialog>

      {/* Income Categories Modal */}
      <Transition show={showIncomeModal} as={Fragment}>
        <Dialog onClose={() => setShowIncomeModal(false)} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" aria-hidden="true" />
          </Transition.Child>

          <div className="fixed inset-0 overflow-y-auto">
            <div className="flex min-h-full items-center justify-center p-4">
              <Transition.Child
                as={Fragment}
                enter="transition ease-out duration-200 transform"
                enterFrom="opacity-0 scale-95"
                enterTo="opacity-100 scale-100"
                leave="transition ease-in duration-150 transform"
                leaveFrom="opacity-100 scale-100"
                leaveTo="opacity-0 scale-95"
              >
                <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                    {t("categoriesPage.incomeSection") || "Income categories"}
                  </Dialog.Title>

                  <form onSubmit={handleSaveIncomeCat} className="mt-4 flex gap-2">
                    <input
                      type="text"
                      required
                      value={incomeCatName}
                      onChange={(e) => setIncomeCatName(e.target.value)}
                      placeholder={t("categoriesPage.form.namePlaceholder") || "New income category"}
                      className="h-9 flex-1 rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-sm text-[var(--color-text-strong)] outline-none focus:border-[var(--color-primary-400)]"
                    />
                    <Button type="submit" variant="primary" size="sm">
                      {editingIncomeCat ? t("common.save") : t("common.add")}
                    </Button>
                  </form>

                  <div className="mt-4 max-h-60 divide-y divide-[var(--color-border-subtle)] overflow-y-auto rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]">
                    {loadingIncome ? (
                      <div className="p-4 text-center text-xs text-[var(--color-text-muted)]">Loading...</div>
                    ) : incomeCategories.length === 0 ? (
                      <div className="p-4 text-center text-xs text-[var(--color-text-muted)]">No income categories.</div>
                    ) : (
                      incomeCategories.map((cat) => {
                        const Icon = getCategoryIcon(cat.icon || "dots");
                        return (
                          <div key={cat.id} className="flex items-center justify-between p-2.5">
                            <div className="flex items-center gap-2">
                              <Icon className="h-4 w-4 text-[var(--color-primary-700)]" />
                              <span className="text-sm font-semibold text-[var(--color-text-strong)]">{cat.name}</span>
                            </div>
                            <div className="flex items-center gap-1">
                              <button
                                type="button"
                                onClick={() => {
                                  setEditingIncomeCat(cat);
                                  setIncomeCatName(cat.name);
                                  setIncomeCatIcon(cat.icon || "dots");
                                }}
                                className="rounded-[6px] p-1 text-[var(--color-text-muted)] hover:bg-[var(--color-surface-default)] hover:text-[var(--color-text-strong)]"
                              >
                                <Pencil className="h-3.5 w-3.5" />
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDeleteIncomeCat(cat)}
                                className="rounded-[6px] p-1 text-[var(--color-error-700)] hover:bg-[var(--color-surface-default)]"
                              >
                                <Trash2 className="h-3.5 w-3.5" />
                              </button>
                            </div>
                          </div>
                        );
                      })
                    )}
                  </div>

                  <div className="mt-5 flex justify-end">
                    <Button variant="secondary" size="sm" onClick={() => setShowIncomeModal(false)}>
                      {t("common.close")}
                    </Button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </ProtectedShell>
  );
}

function ChoiceDialog({
  open,
  onClose,
  title,
  description,
  children,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description: string;
  children: ReactNode;
}) {
  return (
    <Transition show={open} as={Fragment}>
      <Dialog onClose={onClose} className="relative z-50">
        <Transition.Child
          as={Fragment}
          enter="transition-opacity duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="transition-opacity duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
        </Transition.Child>
        <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
          <Transition.Child
            as={Fragment}
            enter="transition duration-200"
            enterFrom="translate-y-2 opacity-0"
            enterTo="translate-y-0 opacity-100"
            leave="transition duration-150"
            leaveFrom="translate-y-0 opacity-100"
            leaveTo="translate-y-2 opacity-0"
          >
            <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
              <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">{title}</Dialog.Title>
              <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                {description}
              </Dialog.Description>
              <div className="mt-5 grid gap-2">{children}</div>
              <div className="mt-4 flex justify-end">
                <Button variant="ghost" onClick={onClose}>
                  {"Close"}
                </Button>
              </div>
            </Dialog.Panel>
          </Transition.Child>
        </div>
      </Dialog>
    </Transition>
  );
}
