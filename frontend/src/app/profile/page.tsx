"use client";

import React, { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { ChevronRight, KeyRound, Mail, ShieldCheck, UserRound } from "lucide-react";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";
import { isUiDemoMode } from "../../lib/ui-demo-mode";
import { demoProfile } from "../../lib/ui-demo-data";
import { Button } from "../../components/button";

type Profile = {
  id: string;
  email: string;
  name?: string;
  googleLinked: boolean;
  hasPassword: boolean;
  createdAt?: string;
  updatedAt?: string;
};
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error)
      return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed. Check API base URL and token.";
}

function formatProfileDate(value?: string) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString();
}

export default function ProfilePage() {
  const { t } = useI18n();
  const notification = useNotification();
  if (isUiDemoMode()) {
    return (
      <ProtectedShell title={t("profile.title")} description={t("profile.userProfile")} hideContentHeader>
        <div className="mx-auto max-w-[760px] space-y-5">
          <section className="rounded-[16px] bg-[linear-gradient(135deg,var(--color-primary-900)_0%,var(--color-primary-600)_100%)] px-5 py-5 text-white shadow-[0_10px_28px_rgba(18,97,79,0.2)]">
            <div className="flex items-center gap-4">
              <div className="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full border-2 border-white/30 bg-white/15 text-lg font-extrabold">
                {demoProfile.name.slice(0, 1).toUpperCase()}
              </div>
              <div className="min-w-0 flex-1">
                <p className="headline-sm truncate text-white">{demoProfile.name}</p>
                <p className="body-sm mt-1 truncate text-white/76">{demoProfile.email}</p>
                <span className="label-md mt-2 inline-flex rounded-full bg-white/14 px-3 py-1 text-white/88">
                  Demo mode
                </span>
              </div>
              <Button
                type="button"
                variant="secondary"
                onClick={() => notification.info("Demo mode: profile changes are disabled.")}
              >
                {t("profile.saveProfile")}
              </Button>
            </div>
          </section>

          <section>
            <p className="eyebrow-label px-1">{t("profile.info")}</p>
            <div className="app-section-card mt-2 overflow-hidden">
              <div className="flex items-center gap-3 border-b border-[var(--color-border-subtle)] px-4 py-3">
                <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <Mail className="h-4 w-4" />
                </div>
                <div className="min-w-0 flex-1">
                  <p className="title-sm text-[var(--color-text-base)]">{t("profile.email")}</p>
                  <div className="body-sm mt-0.5 text-[var(--color-text-muted)]">{demoProfile.email}</div>
                </div>
              </div>

              <div className="border-b border-[var(--color-border-subtle)] px-4 py-3">
                <div className="flex items-start gap-3">
                  <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                    <UserRound className="h-4 w-4" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="title-sm block text-[var(--color-text-base)]">{t("profile.displayName")}</p>
                    <input
                      value={demoProfile.name}
                      disabled
                      className="body-md mt-2 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5 text-slate-900 outline-none opacity-80"
                    />
                    <p className="body-sm mt-2 text-[var(--color-text-muted)]">{t("profile.displayNameHint")}</p>
                  </div>
                </div>
              </div>

              <div className="grid gap-2 px-4 py-3 sm:grid-cols-2">
                <div className="rounded-[10px] bg-[var(--color-surface-muted)] px-3 py-2.5">
                  <p className="eyebrow-label">{t("profile.createdAt")}</p>
                  <div className="body-md mt-1 text-[var(--color-text-base)]">{new Date(demoProfile.createdAt).toLocaleString()}</div>
                </div>
                <div className="rounded-[10px] bg-[var(--color-surface-muted)] px-3 py-2.5">
                  <p className="eyebrow-label">{t("profile.updatedAt")}</p>
                  <div className="body-md mt-1 text-[var(--color-text-base)]">{new Date(demoProfile.updatedAt).toLocaleString()}</div>
                </div>
              </div>
            </div>
          </section>

          <section>
            <p className="eyebrow-label px-1">{t("profile.security")}</p>
            <div className="app-section-card mt-2 overflow-hidden">
              <div className="flex items-center gap-3 border-b border-[var(--color-border-subtle)] px-4 py-3">
                <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <ShieldCheck className="h-4 w-4" />
                </div>
                <div className="min-w-0 flex-1">
                <h2 className="title-sm text-[var(--color-text-base)]">{t("profile.changePassword")}</h2>
                <p className="body-sm mt-0.5 text-[var(--color-text-muted)]">{t("profile.passwordHint")}</p>
                </div>
                <ChevronRight className="h-4 w-4 text-[var(--color-text-muted)]" />
              </div>
              <div className="px-4 py-4">
                <Button type="button" variant="secondary" onClick={() => notification.info("Demo mode: password changes are disabled.")}>
                  {t("profile.updatePassword")}
                </Button>
              </div>
            </div>
          </section>
        </div>
      </ProtectedShell>
    );
  }
  const [profile, setProfile] = useState<Profile | null>(null);
  const [loadingProfile, setLoadingProfile] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [nameInput, setNameInput] = useState("");
  const [savingProfile, setSavingProfile] = useState(false);
  const [profileError, setProfileError] = useState<string | null>(null);

  const [pwdForm, setPwdForm] = useState({ currentPassword: "", newPassword: "" });
  const [savingPassword, setSavingPassword] = useState(false);
  const [passwordError, setPasswordError] = useState<string | null>(null);

  const token = useMemo(
    () => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""),
    [],
  );
  // notification already initialized above
  const isSettingPassword = Boolean(profile?.googleLinked && !profile?.hasPassword);

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const endpoint = API_BASE_URL;
      const res = await fetch(`${endpoint}${path}`, {
        ...options,
        headers: {
          "Content-Type": "application/json",
          ...(options?.headers || {}),
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      });
      const text = await res.text();
      let payload: any = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) {
        throw new Error(extractErrorMessage(payload));
      }
      return payload;
    },
    [token],
  );

  const loadProfile = useCallback(async () => {
    setLoadingProfile(true);
    setLoadError(null);
    try {
      const res = await request<Profile>("/users/me");
      setProfile(res);
      setNameInput(res.name || "");
    } catch (err: any) {
      setLoadError(err?.message || t("profile.errors.load"));
    } finally {
      setLoadingProfile(false);
    }
  }, [request, t]);

  useEffect(() => {
    loadProfile();
  }, [loadProfile]);

  const handleProfileSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSavingProfile(true);
    setProfileError(null);
    try {
      const body = { name: nameInput };
      const res = await request<Profile>("/users/me", { method: "PATCH", body: JSON.stringify(body) });
      setProfile(res);
      notification.success(t("profile.status.profileUpdated"));
    } catch (err: any) {
      setProfileError(err?.message || t("profile.errors.updateProfile"));
    } finally {
      setSavingProfile(false);
    }
  };

  const handlePasswordSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSavingPassword(true);
    setPasswordError(null);
    try {
      await request<void>("/users/me/password", {
        method: "POST",
        body: JSON.stringify(
          isSettingPassword
            ? { newPassword: pwdForm.newPassword }
            : { currentPassword: pwdForm.currentPassword, newPassword: pwdForm.newPassword },
        ),
      });
      notification.success(t("profile.status.passwordUpdated"));
      setPwdForm({ currentPassword: "", newPassword: "" });
    } catch (err: any) {
      setPasswordError(err?.message || t("profile.errors.updatePassword"));
    } finally {
      setSavingPassword(false);
    }
  };

  const profileBadge = profile?.googleLinked
    ? t("profile.googleLinkedHint")
    : profile?.hasPassword
      ? t("profile.changePassword")
      : t("profile.setPassword");
  const heroName = profile?.name?.trim() || nameInput.trim() || t("profile.userProfile");
  const heroEmail = profile?.email?.trim() || "user@example.com";

  return (
    <ProtectedShell title={t("profile.title")} description={t("profile.userProfile")} hideContentHeader>
      {loadError && (
        <div className="body-md rounded-[14px] border border-rose-200 bg-rose-50 px-4 py-3 text-rose-700">
          {loadError}
        </div>
      )}

      <div className="mx-auto max-w-[760px] space-y-5">
        <section className="rounded-[16px] bg-[linear-gradient(135deg,var(--color-primary-900)_0%,var(--color-primary-600)_100%)] px-5 py-5 text-white shadow-[0_10px_28px_rgba(18,97,79,0.2)]">
          <div className="flex items-center gap-4">
            <div className="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full border-2 border-white/30 bg-white/15 text-lg font-extrabold">
              {heroName.slice(0, 1).toUpperCase()}
            </div>
            <div className="min-w-0 flex-1">
              <p className="headline-sm truncate text-white">{heroName}</p>
              <p className="body-sm mt-1 truncate text-white/76">{heroEmail}</p>
              <span className="label-md mt-2 inline-flex rounded-full bg-white/14 px-3 py-1 text-white/88">
                {profileBadge}
              </span>
            </div>
            <button
              type="button"
              onClick={() =>
                document
                  .getElementById("profile-display-name")
                  ?.scrollIntoView({ behavior: "smooth", block: "center" })
              }
              className="label-lg inline-flex rounded-[10px] border border-white/30 px-3 py-2 text-white transition hover:bg-white/10"
            >
              {t("profile.saveProfile")}
            </button>
          </div>
        </section>

        <section>
          <p className="eyebrow-label px-1">{t("profile.info")}</p>
          <div className="app-section-card mt-2 overflow-hidden">
            <form onSubmit={handleProfileSubmit}>
              <div className="flex items-center gap-3 border-b border-[var(--color-border-subtle)] px-4 py-3">
                <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <Mail className="h-4 w-4" />
                </div>
                <div className="min-w-0 flex-1">
                  <p className="title-sm text-[var(--color-text-base)]">{t("profile.email")}</p>
                  <div className="body-sm mt-0.5 text-[var(--color-text-muted)]">
                    {loadingProfile ? <Skeleton className="h-4 w-40" /> : profile?.email || "—"}
                  </div>
                </div>
              </div>

              <div className="border-b border-[var(--color-border-subtle)] px-4 py-3">
                <div className="flex items-start gap-3">
                  <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                    <UserRound className="h-4 w-4" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <label
                      htmlFor="profile-display-name"
                      className="title-sm block text-[var(--color-text-base)]"
                    >
                      {t("profile.displayName")}
                    </label>
                    <input
                      id="profile-display-name"
                      value={nameInput}
                      onChange={(e) => setNameInput(e.target.value)}
                      placeholder={t("profile.displayNamePlaceholder")}
                      className="body-md mt-2 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5 text-slate-900 outline-none transition focus:border-[var(--color-primary-500)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                    />
                    <p className="body-sm mt-2 text-[var(--color-text-muted)]">
                      {t("profile.displayNameHint")}
                    </p>
                  </div>
                </div>
              </div>

              <div className="grid gap-2 px-4 py-3 sm:grid-cols-2">
                <div className="rounded-[10px] bg-[var(--color-surface-muted)] px-3 py-2.5">
                  <p className="eyebrow-label">{t("profile.createdAt")}</p>
                  <div className="body-md mt-1 text-[var(--color-text-base)]">
                    {loadingProfile ? (
                      <Skeleton className="h-4 w-24" />
                    ) : (
                      formatProfileDate(profile?.createdAt)
                    )}
                  </div>
                </div>
                <div className="rounded-[10px] bg-[var(--color-surface-muted)] px-3 py-2.5">
                  <p className="eyebrow-label">{t("profile.updatedAt")}</p>
                  <div className="body-md mt-1 text-[var(--color-text-base)]">
                    {loadingProfile ? (
                      <Skeleton className="h-4 w-24" />
                    ) : (
                      formatProfileDate(profile?.updatedAt)
                    )}
                  </div>
                </div>
              </div>

              {profileError ? (
                <div className="body-md mx-4 mb-3 rounded-[10px] border border-rose-200 bg-rose-50 px-3 py-2 text-rose-700">
                  {profileError}
                </div>
              ) : null}

              <div className="flex justify-end px-4 pb-4">
                <button
                  type="submit"
                  disabled={savingProfile}
                  className="label-lg rounded-[10px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 py-2.5 text-white shadow-[var(--shadow-button-primary)] transition hover:opacity-95 disabled:cursor-not-allowed disabled:opacity-70"
                >
                  {savingProfile ? t("common.loading") : t("profile.saveProfile")}
                </button>
              </div>
            </form>
          </div>
        </section>

        <section>
          <p className="eyebrow-label px-1">{t("profile.security")}</p>
          <div className="app-section-card mt-2 overflow-hidden">
            <div className="flex items-center gap-3 border-b border-[var(--color-border-subtle)] px-4 py-3">
              <div className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                <ShieldCheck className="h-4 w-4" />
              </div>
              <div className="min-w-0 flex-1">
                <h2 className="title-sm text-[var(--color-text-base)]">
                  {isSettingPassword ? t("profile.setPassword") : t("profile.changePassword")}
                </h2>
                <p className="body-sm mt-0.5 text-[var(--color-text-muted)]">
                  {profile?.googleLinked ? t("profile.googleLinkedHint") : t("profile.passwordHint")}
                </p>
              </div>
              <ChevronRight className="h-4 w-4 text-[var(--color-text-muted)]" />
            </div>

            <form className="px-4 py-3" onSubmit={handlePasswordSubmit}>
              {profile?.googleLinked ? (
                <div className="body-md mb-3 rounded-[10px] border border-sky-100 bg-sky-50 px-3 py-2 text-sky-700">
                  {isSettingPassword ? t("profile.googleOnlyHint") : t("profile.googleLinkedHint")}
                </div>
              ) : null}

              {!isSettingPassword ? (
                <label className="block">
                  <span className="title-sm text-slate-700">{t("profile.currentPassword")}</span>
                  <div className="mt-2 flex items-center gap-3 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5">
                    <KeyRound className="h-4 w-4 text-[var(--color-text-muted)]" />
                    <input
                      type="password"
                      value={pwdForm.currentPassword}
                      onChange={(e) => setPwdForm((f) => ({ ...f, currentPassword: e.target.value }))}
                      required
                      autoComplete="current-password"
                      className="body-md min-w-0 flex-1 bg-transparent text-slate-900 outline-none"
                    />
                  </div>
                </label>
              ) : null}

              <label className="mt-3 block">
                <span className="title-sm text-slate-700">{t("profile.newPassword")}</span>
                <div className="mt-2 flex items-center gap-3 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5">
                  <KeyRound className="h-4 w-4 text-[var(--color-text-muted)]" />
                  <input
                    type="password"
                    value={pwdForm.newPassword}
                    onChange={(e) => setPwdForm((f) => ({ ...f, newPassword: e.target.value }))}
                    required
                    minLength={6}
                    autoComplete="new-password"
                    className="body-md min-w-0 flex-1 bg-transparent text-slate-900 outline-none"
                  />
                </div>
                <p className="body-sm mt-2 text-slate-500">{t("profile.passwordHint")}</p>
              </label>

              {passwordError ? (
                <div className="body-md mt-3 rounded-[10px] border border-rose-200 bg-rose-50 px-3 py-2 text-rose-700">
                  {passwordError}
                </div>
              ) : null}

              <div className="mt-4 flex justify-end">
                <button
                  type="submit"
                  disabled={savingPassword}
                  className="label-lg rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-text-strong)] px-4 py-2.5 text-white shadow-[var(--shadow-soft)] transition hover:opacity-95 disabled:cursor-not-allowed disabled:opacity-70"
                >
                  {savingPassword
                    ? t("common.loading")
                    : isSettingPassword
                      ? t("profile.setPasswordAction")
                      : t("profile.updatePassword")}
                </button>
              </div>
            </form>
          </div>
        </section>
      </div>
    </ProtectedShell>
  );
}
