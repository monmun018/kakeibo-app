"use client";

import React, { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";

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

export default function ProfilePage() {
  const { t } = useI18n();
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
  const notification = useNotification();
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

  return (
    <ProtectedShell title={t("profile.title")} description={t("profile.userProfile")}>
      {loadError && (
        <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {loadError}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <section className="app-section-card p-6">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-semibold uppercase tracking-wide text-slate-500">
                {t("profile.info")}
              </p>
              <h2 className="text-xl font-bold text-slate-900">{t("profile.userProfile")}</h2>
            </div>
          </div>

          <form className="mt-4 space-y-4" onSubmit={handleProfileSubmit}>
            <label className="block space-y-1">
              <span className="text-sm font-semibold text-slate-700">{t("profile.email")}</span>
              <div className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-sm text-slate-700">
                {loadingProfile ? <Skeleton className="h-4 w-40" /> : profile?.email || "—"}
              </div>
            </label>

            <label className="block space-y-2">
              <span className="text-sm font-semibold text-slate-700">{t("profile.displayName")}</span>
              <input
                value={nameInput}
                onChange={(e) => setNameInput(e.target.value)}
                placeholder={t("profile.displayNamePlaceholder")}
                className="w-full rounded-[18px] border border-[var(--color-border-default)] px-4 py-3 text-slate-900 shadow-[var(--shadow-soft)] outline-none transition focus:border-[var(--color-primary-500)] focus:ring-4 focus:ring-[var(--focus-ring)]"
              />
              <p className="text-xs text-slate-500">{t("profile.displayNameHint")}</p>
            </label>

            <div className="grid gap-2 text-sm text-slate-600 sm:grid-cols-2">
              <div className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2">
                <p className="text-xs uppercase tracking-wide text-slate-500">{t("profile.createdAt")}</p>
                <div className="font-semibold text-slate-800">
                  {loadingProfile ? (
                    <Skeleton className="h-4 w-24" />
                  ) : profile?.createdAt ? (
                    new Date(profile.createdAt).toLocaleString()
                  ) : (
                    "—"
                  )}
                </div>
              </div>
              <div className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2">
                <p className="text-xs uppercase tracking-wide text-slate-500">{t("profile.updatedAt")}</p>
                <div className="font-semibold text-slate-800">
                  {loadingProfile ? (
                    <Skeleton className="h-4 w-24" />
                  ) : profile?.updatedAt ? (
                    new Date(profile.updatedAt).toLocaleString()
                  ) : (
                    "—"
                  )}
                </div>
              </div>
            </div>

            {profileError && (
              <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
                {profileError}
              </div>
            )}

            <div className="flex justify-end">
              <button
                type="submit"
                disabled={savingProfile}
                className="rounded-full bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 py-2.5 text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:opacity-95 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-primary-500)] disabled:cursor-not-allowed disabled:opacity-70"
              >
                {savingProfile ? t("common.loading") : t("profile.saveProfile")}
              </button>
            </div>
          </form>
        </section>

        <section className="app-section-card p-6">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-semibold uppercase tracking-wide text-slate-500">
                {t("profile.security")}
              </p>
              <h2 className="text-xl font-bold text-slate-900">
                {isSettingPassword ? t("profile.setPassword") : t("profile.changePassword")}
              </h2>
            </div>
          </div>

          <form className="mt-4 space-y-4" onSubmit={handlePasswordSubmit}>
            {profile?.googleLinked ? (
              <div className="rounded-lg border border-sky-100 bg-sky-50 px-3 py-2 text-sm text-sky-700">
                {isSettingPassword ? t("profile.googleOnlyHint") : t("profile.googleLinkedHint")}
              </div>
            ) : null}

            {!isSettingPassword && (
              <label className="block space-y-2">
                <span className="text-sm font-semibold text-slate-700">{t("profile.currentPassword")}</span>
                <input
                  type="password"
                  value={pwdForm.currentPassword}
                  onChange={(e) => setPwdForm((f) => ({ ...f, currentPassword: e.target.value }))}
                  required
                  autoComplete="current-password"
                  className="w-full rounded-[18px] border border-[var(--color-border-default)] px-4 py-3 text-slate-900 shadow-[var(--shadow-soft)] outline-none transition focus:border-[var(--color-primary-500)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                />
              </label>
            )}

            <label className="block space-y-2">
              <span className="text-sm font-semibold text-slate-700">{t("profile.newPassword")}</span>
              <input
                type="password"
                value={pwdForm.newPassword}
                onChange={(e) => setPwdForm((f) => ({ ...f, newPassword: e.target.value }))}
                required
                minLength={6}
                autoComplete="new-password"
                className="w-full rounded-[18px] border border-[var(--color-border-default)] px-4 py-3 text-slate-900 shadow-[var(--shadow-soft)] outline-none transition focus:border-[var(--color-primary-500)] focus:ring-4 focus:ring-[var(--focus-ring)]"
              />
              <p className="text-xs text-slate-500">{t("profile.passwordHint")}</p>
            </label>

            {passwordError && (
              <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
                {passwordError}
              </div>
            )}

            <div className="flex justify-end">
              <button
                type="submit"
                disabled={savingPassword}
                className="rounded-full border border-[var(--color-border-default)] bg-[var(--color-text-strong)] px-4 py-2.5 text-sm font-semibold text-white shadow-[var(--shadow-soft)] transition hover:opacity-95 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-800 disabled:cursor-not-allowed disabled:opacity-70"
              >
                {savingPassword
                  ? t("common.loading")
                  : isSettingPassword
                    ? t("profile.setPasswordAction")
                    : t("profile.updatePassword")}
              </button>
            </div>
          </form>
        </section>
      </div>
    </ProtectedShell>
  );
}
