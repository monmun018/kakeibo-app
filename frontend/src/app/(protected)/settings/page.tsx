"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, useEffect, useState } from "react";
import {
  BarChart3,
  CalendarDays,
  ChevronRight,
  Coins,
  FileUp,
  Globe,
  KeyRound,
  Moon,
  Phone,
  ShieldCheck,
  Trash2,
  Zap,
} from "lucide-react";
import { Button } from "../../../components/button";
import { ProtectedShell } from "../../../components/protected-shell";
import { useI18n } from "../../../components/i18n-provider";
import { Surface } from "../../../components/ui/surface";
import { useNotification } from "../../../components/notification-provider";
import { ToggleSwitch } from "../../../components/ui/toggle-switch";
import { getAccessToken } from "../../../lib/auth-client";
import { applyThemeToDocument, loadAppSettings, saveAppSettings, type AppSettings, type ThemeMode } from "../../../lib/app-settings";
import type { Locale } from "../../../i18n/translations";
import { extractErrorMessage, localizedFetch } from "../../../lib/api-error";

const API_BASE_URL = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");
const currencyOptions = ["VND", "JPY", "USD"];

function downloadJson(filename: string, data: unknown) {
  const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

function settingRow({
  icon,
  title,
  subtitle,
  right,
  onClick,
  tone = "default",
}: {
  icon: React.ReactNode;
  title: string;
  subtitle?: string;
  right?: React.ReactNode;
  onClick?: () => void;
  tone?: "default" | "danger";
}) {
  const interactive = Boolean(onClick);
  const hasTrailingContent = Boolean(right);
  const showChevron = interactive && !right;
  const className = `flex w-full items-center gap-4 px-4 py-[13px] text-left transition ${
    interactive ? "hover:bg-[var(--color-bg-subtle)]/50" : ""
  }`;
  const content = (
    <>
      <span
        className={`inline-flex h-11 w-11 items-center justify-center rounded-[12px] ${
          tone === "danger"
            ? "bg-[var(--color-error-100)] text-[var(--color-error-800)] ring-1 ring-[var(--color-error-200)]"
            : "bg-[var(--color-bg-subtle)] text-[var(--color-text-muted)]"
        }`}
      >
        {icon}
      </span>
      <span className="min-w-0 flex-1">
        <span className={`title-sm block ${tone === "danger" ? "text-[var(--color-error-900)]" : "text-[var(--color-text-base)]"}`}>
          {title}
        </span>
        {subtitle ? <span className="body-sm mt-1 block text-[var(--color-text-muted)]">{subtitle}</span> : null}
      </span>
      {right ? <span className="shrink-0">{right}</span> : null}
      {showChevron ? <ChevronRight className="ml-2 h-4 w-4 text-[var(--color-text-muted)]" aria-hidden="true" /> : null}
    </>
  );

  if (interactive && !hasTrailingContent) {
    return (
      <button type="button" onClick={onClick} className={className}>
        {content}
      </button>
    );
  }

  return (
    <div
      role={interactive ? "button" : undefined}
      tabIndex={interactive ? 0 : undefined}
      onClick={onClick}
      onKeyDown={
        interactive
          ? (event) => {
              if (event.key === "Enter" || event.key === " ") {
                event.preventDefault();
                onClick?.();
              }
            }
          : undefined
      }
      className={className}
    >
      {content}
    </div>
  );
}

const languageOptions: Array<{ id: Locale; label: string }> = [
  { id: "vi", label: "Tiếng Việt" },
  { id: "en", label: "English" },
  { id: "ja", label: "日本語" },
];

export default function SettingsPage() {
  const { lang, setLang, t } = useI18n();
  const notification = useNotification();
  const [settings, setSettings] = useState<AppSettings>(() => loadAppSettings());
  const [currencyOpen, setCurrencyOpen] = useState(false);
  const [languageOpen, setLanguageOpen] = useState(false);
  const [changePasswordOpen, setChangePasswordOpen] = useState(false);
  const [twoFaOpen, setTwoFaOpen] = useState(false);
  const [premiumOpen, setPremiumOpen] = useState(false);
  const [deleteAccountOpen, setDeleteAccountOpen] = useState(false);
  const [termsOpen, setTermsOpen] = useState(false);
  const [privacyOpen, setPrivacyOpen] = useState(false);
  const [saved, setSaved] = useState(false);
  const [baseCurrency, setBaseCurrency] = useState(settings.preferredCurrency || "VND");
  const [savingCurrency, setSavingCurrency] = useState(false);

  const theme: ThemeMode = settings.theme;
  const currentLanguageLabel = lang === "ja" ? "日本語" : lang === "en" ? "English" : "Tiếng Việt";

  useEffect(() => {
    applyThemeToDocument(settings.theme);
    saveAppSettings(settings);
  }, [settings]);

  useEffect(() => {
    let cancelled = false;
    async function loadProfileCurrency() {
      const token = getAccessToken();
      if (!token) return;
      try {
        const res = await localizedFetch(t, `${API_BASE_URL}/users/me`, {
          headers: { Authorization: `Bearer ${token}` },
        });
        if (!res.ok) return;
        const profile = (await res.json()) as { baseCurrency?: string | null };
        const nextCurrency = profile.baseCurrency?.trim().toUpperCase();
        if (!cancelled && nextCurrency) {
          setBaseCurrency(nextCurrency);
          setSettings((prev) => ({ ...prev, preferredCurrency: nextCurrency }));
        }
      } catch {
        // Keep local setting when the profile endpoint is unavailable.
      }
    }
    loadProfileCurrency();
    return () => {
      cancelled = true;
    };
  }, [t]);

  const saveBaseCurrency = async (currency: string) => {
    const normalized = currency.trim().toUpperCase();
    setSavingCurrency(true);
    try {
      const token = getAccessToken();
      const res = await localizedFetch(t, `${API_BASE_URL}/users/me`, {
        method: "PATCH",
        headers: {
          "Content-Type": "application/json",
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
        body: JSON.stringify({ baseCurrency: normalized }),
      });
      if (!res.ok) {
        const payload = await res.json().catch(() => null);
        throw new Error(extractErrorMessage(payload, t));
      }
      setBaseCurrency(normalized);
      setSettings((prev) => ({ ...prev, preferredCurrency: normalized }));
      setCurrencyOpen(false);
      notification.success("Đã cập nhật tiền tệ cơ sở.");
    } catch (err: any) {
      notification.error(err?.message || "Không lưu được tiền tệ cơ sở.");
    } finally {
      setSavingCurrency(false);
    }
  };

  const sectionLabelClass =
    "px-1 label-sm font-bold uppercase tracking-[0.06em] text-[var(--color-text-muted)]";

  return (
    <ProtectedShell
      title={t("nav.settings")}
      description="Tune how amounts and balances are displayed across the signed-in workspace."
      hideContentHeader
    >
      <div className="space-y-5">
        <div>
          <h1 className="display-sm text-[var(--color-text-strong)]">Cài đặt</h1>
          <p className="body-md mt-1 text-[var(--color-text-muted)]">Tùy chỉnh ứng dụng theo nhu cầu của bạn</p>
        </div>

        <div className="mx-auto w-full max-w-[640px] space-y-5">
          {/* Block 1: User card */}
          <Surface padding="none" className="overflow-hidden rounded-[18px]">
            <div className="flex items-center gap-4 bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-5 py-5 text-white">
              <div className="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full border-2 border-white/25 bg-white/10 text-lg font-extrabold">
                U
              </div>
              <div className="min-w-0 flex-1">
                <p className="headline-sm truncate text-white">Người dùng</p>
                <p className="body-sm mt-1 truncate text-white/75">user@example.com</p>
                <span className="label-md mt-2 inline-flex items-center gap-2 rounded-full bg-white/12 px-3 py-1 text-white/88">
                  <span className="inline-flex h-4 w-4 items-center justify-center rounded-full bg-white/18 text-[10px] font-bold">
                    FREE
                  </span>
                  Tài khoản miễn phí
                </span>
              </div>
              <button
                type="button"
                onClick={() => (window.location.href = "/profile")}
                className="inline-flex items-center justify-center rounded-[14px] border border-white/25 bg-white/8 px-4 py-2 text-sm font-semibold text-white transition hover:bg-white/12"
              >
                Sửa
              </button>
            </div>
          </Surface>

          {/* Block 2: Tùy chỉnh */}
          <div>
            <p className={sectionLabelClass}>TÙY CHỈNH</p>
            <Surface padding="none" className="mt-2 overflow-hidden rounded-[18px] shadow-[var(--shadow-soft)]">
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {settingRow({
                  icon: <Coins className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Tiền tệ cơ sở",
                  subtitle: baseCurrency,
                  onClick: () => setCurrencyOpen(true),
                })}
                {settingRow({
                  icon: <Globe className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Ngôn ngữ",
                  subtitle: currentLanguageLabel,
                  onClick: () => setLanguageOpen(true),
                })}
                {settingRow({
                  icon: <Moon className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Giao diện tối",
                  right: (
                    <ToggleSwitch
                      checked={theme === "dark"}
                      onChange={(next) =>
                        setSettings((prev) => ({
                          ...prev,
                          theme: next ? "dark" : "light",
                        }))
                      }
                      aria-label="Toggle dark mode"
                    />
                  ),
                  onClick: () =>
                    setSettings((prev) => ({
                      ...prev,
                      theme: prev.theme === "dark" ? "light" : "dark",
                    })),
                })}
              </div>
            </Surface>
          </div>

          {/* Block 3: Thông báo */}
          <div>
            <p className={sectionLabelClass}>THÔNG BÁO</p>
            <Surface padding="none" className="mt-2 overflow-hidden rounded-[14px] shadow-[var(--shadow-soft)]">
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {settingRow({
                  icon: <BarChart3 className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Cảnh báo vượt ngân sách",
                  subtitle: "Khi chi tiêu vượt hạn mức",
                  right: (
                    <ToggleSwitch
                      checked={settings.notifications.budgetOverrun}
                      onChange={(next) =>
                        setSettings((prev) => ({
                          ...prev,
                          notifications: { ...prev.notifications, budgetOverrun: next },
                        }))
                      }
                      aria-label="Toggle budget overrun notification"
                    />
                  ),
                  onClick: () =>
                    setSettings((prev) => ({
                      ...prev,
                      notifications: { ...prev.notifications, budgetOverrun: !prev.notifications.budgetOverrun },
                    })),
                })}

                {settingRow({
                  icon: <Phone className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Nhắc nhở ghi giao dịch",
                  subtitle: `Hàng ngày lúc ${settings.notifications.dailyReminderTime}`,
                  right: (
                    <ToggleSwitch
                      checked={settings.notifications.dailyReminder}
                      onChange={(next) =>
                        setSettings((prev) => ({
                          ...prev,
                          notifications: { ...prev.notifications, dailyReminder: next },
                        }))
                      }
                      aria-label="Toggle daily reminder"
                    />
                  ),
                  onClick: () =>
                    setSettings((prev) => ({
                      ...prev,
                      notifications: { ...prev.notifications, dailyReminder: !prev.notifications.dailyReminder },
                    })),
                })}

                {settingRow({
                  icon: <CalendarDays className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Tóm tắt hàng tuần",
                  subtitle: "Mỗi Chủ nhật",
                  right: (
                    <ToggleSwitch
                      checked={settings.notifications.weeklySummary}
                      onChange={(next) =>
                        setSettings((prev) => ({
                          ...prev,
                          notifications: { ...prev.notifications, weeklySummary: next },
                        }))
                      }
                      aria-label="Toggle weekly summary"
                    />
                  ),
                  onClick: () =>
                    setSettings((prev) => ({
                      ...prev,
                      notifications: { ...prev.notifications, weeklySummary: !prev.notifications.weeklySummary },
                    })),
                })}

                {settingRow({
                  icon: <Zap className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Nhắc nhở thẻ tín dụng",
                  subtitle: `${settings.notifications.creditCardReminderDaysBefore} ngày trước ngày đáo hạn`,
                  right: (
                    <ToggleSwitch
                      checked={settings.notifications.creditCardReminder}
                      onChange={(next) =>
                        setSettings((prev) => ({
                          ...prev,
                          notifications: { ...prev.notifications, creditCardReminder: next },
                        }))
                      }
                      aria-label="Toggle credit card reminder"
                    />
                  ),
                  onClick: () =>
                    setSettings((prev) => ({
                      ...prev,
                      notifications: { ...prev.notifications, creditCardReminder: !prev.notifications.creditCardReminder },
                    })),
                })}
              </div>
            </Surface>
          </div>

          {/* Block 4: Bảo mật */}
          <div>
            <p className={sectionLabelClass}>BẢO MẬT</p>
            <Surface padding="none" className="mt-2 overflow-hidden rounded-[14px] shadow-[var(--shadow-soft)]">
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {settingRow({
                  icon: <KeyRound className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Đổi mật khẩu",
                  onClick: () => setChangePasswordOpen(true),
                })}
                {settingRow({
                  icon: <ShieldCheck className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Xác thực hai yếu tố",
                  subtitle: settings.security.twoFactorEnabled ? "Đang bật" : "Chưa bật",
                  onClick: () => setTwoFaOpen(true),
                })}
                {settingRow({
                  icon: <Phone className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Khoá ứng dụng",
                  subtitle: settings.security.appLockMethod,
                  right: (
                    <ToggleSwitch
                      checked={settings.security.appLockEnabled}
                      onChange={(next) =>
                        setSettings((prev) => ({
                          ...prev,
                          security: { ...prev.security, appLockEnabled: next },
                        }))
                      }
                      aria-label="Toggle app lock"
                    />
                  ),
                  onClick: () =>
                    setSettings((prev) => ({
                      ...prev,
                      security: { ...prev.security, appLockEnabled: !prev.security.appLockEnabled },
                    })),
                })}
              </div>
            </Surface>
          </div>

          {/* Block 5: Dữ liệu & Tài khoản */}
          <div>
            <p className={sectionLabelClass}>DỮ LIỆU &amp; TÀI KHOẢN</p>
            <Surface padding="none" className="mt-2 overflow-hidden rounded-[14px] shadow-[var(--shadow-soft)]">
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {settingRow({
                  icon: <Zap className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Nâng cấp Premium",
                  subtitle: "Mở khoá tất cả tính năng",
                  onClick: () => setPremiumOpen(true),
                })}
                {settingRow({
                  icon: <FileUp className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Xuất dữ liệu",
                  onClick: () => {
                    downloadJson("kakeibo-export.json", { exportedAt: new Date().toISOString(), settings });
                    notification.success("Export started.");
                  },
                })}
                {settingRow({
                  icon: <Trash2 className="h-[15px] w-[15px]" aria-hidden="true" />,
                  title: "Xóa tài khoản",
                  subtitle: "Xóa vĩnh viễn dữ liệu",
                  tone: "danger",
                  onClick: () => setDeleteAccountOpen(true),
                })}
              </div>
            </Surface>
          </div>

          {/* Block 6: Thông tin */}
          <div>
            <p className={sectionLabelClass}>THÔNG TIN</p>
            <Surface padding="none" className="mt-2 overflow-hidden rounded-[14px] shadow-[var(--shadow-soft)]">
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {settingRow({
                  icon: <span className="text-base">📋</span>,
                  title: "Phiên bản",
                  subtitle: "Kakeibo v1.0.0",
                })}
                {settingRow({
                  icon: <span className="text-base">📜</span>,
                  title: "Điều khoản sử dụng",
                  onClick: () => setTermsOpen(true),
                })}
                {settingRow({
                  icon: <span className="text-base">🔒</span>,
                  title: "Chính sách quyền riêng tư",
                  onClick: () => setPrivacyOpen(true),
                })}
              </div>
            </Surface>
          </div>

          <button
            type="button"
            onClick={() => {
              setSaved(true);
              notification.success("✓ Đã lưu cài đặt");
              window.setTimeout(() => setSaved(false), 2000);
            }}
            className={`w-full rounded-[14px] px-4 py-3 text-sm font-bold text-white shadow-[0_10px_26px_rgba(29,140,112,0.22)] transition ${
              saved
                ? "bg-[var(--color-success-600)]"
                : "bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] hover:opacity-95"
            }`}
          >
            {saved ? "✓ Đã lưu cài đặt" : "Lưu cài đặt"}
          </button>
        </div>
      </div>

      <Transition show={termsOpen} as={Fragment}>
        <Dialog onClose={() => setTermsOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Điều khoản sử dụng</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Nội dung điều khoản sử dụng chính thức.
                </Dialog.Description>
                <div className="mt-5 flex justify-end">
                  <Button variant="secondary" onClick={() => setTermsOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={privacyOpen} as={Fragment}>
        <Dialog onClose={() => setPrivacyOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Chính sách quyền riêng tư</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Chính sách bảo vệ quyền riêng tư và dữ liệu người dùng.
                </Dialog.Description>
                <div className="mt-5 flex justify-end">
                  <Button variant="secondary" onClick={() => setPrivacyOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={changePasswordOpen} as={Fragment}>
        <Dialog onClose={() => setChangePasswordOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Đổi mật khẩu</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Thay đổi mật khẩu đăng nhập tài khoản.
                </Dialog.Description>
                <div className="mt-5 flex justify-end gap-2">
                  <Button variant="secondary" onClick={() => setChangePasswordOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                  <Button
                    variant="primary"
                    onClick={() => {
                      setChangePasswordOpen(false);
                      notification.success("Saved.");
                    }}
                  >
                    Lưu
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={twoFaOpen} as={Fragment}>
        <Dialog onClose={() => setTwoFaOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Xác thực hai yếu tố</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Bật 2FA để tăng bảo mật cho tài khoản của bạn.
                </Dialog.Description>
                <div className="mt-4 flex items-center justify-between rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-4 py-3">
                  <div>
                    <p className="title-sm text-[var(--color-text-strong)]">Trạng thái</p>
                    <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                      {settings.security.twoFactorEnabled ? "Đang bật" : "Chưa bật"}
                    </p>
                  </div>
                  <ToggleSwitch
                    checked={settings.security.twoFactorEnabled}
                    onChange={(next) =>
                      setSettings((prev) => ({
                        ...prev,
                        security: { ...prev.security, twoFactorEnabled: next },
                      }))
                    }
                    aria-label="Toggle two factor authentication"
                  />
                </div>
                <div className="mt-5 flex justify-end">
                  <Button variant="secondary" onClick={() => setTwoFaOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={premiumOpen} as={Fragment}>
        <Dialog onClose={() => setPremiumOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Nâng cấp Premium</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Sử dụng không giới hạn các tính năng cao cấp.
                </Dialog.Description>
                <div className="mt-5 flex items-center justify-between rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-4 py-3">
                  <div>
                    <p className="title-sm text-[var(--color-text-strong)]">Trạng thái</p>
                    <p className="body-sm mt-1 text-[var(--color-text-muted)]">{settings.account.premium ? "Premium" : "Free"}</p>
                  </div>
                  <Button
                    variant={settings.account.premium ? "secondary" : "primary"}
                    onClick={() => {
                      setSettings((prev) => ({ ...prev, account: { ...prev.account, premium: !prev.account.premium } }));
                      notification.success("Saved.");
                    }}
                  >
                    {settings.account.premium ? "Hạ cấp" : "Nâng cấp"}
                  </Button>
                </div>
                <div className="mt-5 flex justify-end">
                  <Button variant="secondary" onClick={() => setPremiumOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={deleteAccountOpen} as={Fragment}>
        <Dialog onClose={() => setDeleteAccountOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Xóa tài khoản</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Xóa vĩnh viễn tài khoản và toàn bộ dữ liệu của bạn khỏi hệ thống. Thao tác này không thể hoàn tác.
                </Dialog.Description>
                <div className="mt-5 flex justify-end gap-2">
                  <Button variant="secondary" onClick={() => setDeleteAccountOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                  <Button
                    variant="danger"
                    onClick={() => {
                      localStorage.clear();
                      setDeleteAccountOpen(false);
                      notification.success("Deleted.");
                      window.location.href = "/";
                    }}
                  >
                    Xóa
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={currencyOpen} as={Fragment}>
        <Dialog onClose={() => setCurrencyOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Tiền tệ cơ sở</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">
                  Dashboard sẽ quy đổi tổng tài sản, thu/chi và biểu đồ về đơn vị này.
                </Dialog.Description>
                <div className="mt-4 grid gap-2">
                  {currencyOptions.map((cur) => (
                    <button
                      key={cur}
                      type="button"
                      disabled={savingCurrency}
                      onClick={() => saveBaseCurrency(cur)}
                      className={`flex items-center justify-between rounded-[14px] border px-4 py-3 text-left transition ${
                        baseCurrency === cur
                          ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                          : "border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-text-base)] hover:bg-[var(--color-bg-subtle)]"
                      }`}
                    >
                      <span className="title-sm">{cur}</span>
                      {baseCurrency === cur ? <span className="label-md">✓</span> : null}
                    </button>
                  ))}
                </div>
                <div className="mt-4 flex justify-end">
                  <Button variant="secondary" onClick={() => setCurrencyOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={languageOpen} as={Fragment}>
        <Dialog onClose={() => setLanguageOpen(false)} className="relative z-50">
          <Transition.Child as={Fragment} enter="transition-opacity duration-200" enterFrom="opacity-0" enterTo="opacity-100" leave="transition-opacity duration-150" leaveFrom="opacity-100" leaveTo="opacity-0">
            <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
          </Transition.Child>
          <div className="fixed inset-0 flex items-end justify-center p-4 sm:items-center">
            <Transition.Child as={Fragment} enter="transition duration-200 transform" enterFrom="opacity-0 translate-y-2" enterTo="opacity-100 translate-y-0" leave="transition duration-150 transform" leaveFrom="opacity-100 translate-y-0" leaveTo="opacity-0 translate-y-2">
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-raised)]">
                <Dialog.Title className="headline-sm text-[var(--color-text-strong)]">Ngôn ngữ</Dialog.Title>
                <Dialog.Description className="body-md mt-2 text-[var(--color-text-muted)]">Chọn ngôn ngữ hiển thị.</Dialog.Description>
                <div className="mt-4 grid gap-2">
                  {languageOptions.map((loc) => (
                    <button
                      key={loc.id}
                      type="button"
                      onClick={() => {
                        setLang(loc.id);
                        setLanguageOpen(false);
                        notification.success("Saved.");
                      }}
                      className="flex items-center justify-between rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-4 py-3 text-left text-[var(--color-text-base)] transition hover:bg-[var(--color-bg-subtle)]"
                    >
                      <span className="title-sm">{loc.label}</span>
                      <span className="label-md">{lang === loc.id ? "✓" : ""}</span>
                    </button>
                  ))}
                </div>
                <div className="mt-4 flex justify-end">
                  <Button variant="secondary" onClick={() => setLanguageOpen(false)}>
                    {t("common.cancel")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>
    </ProtectedShell>
  );
}
