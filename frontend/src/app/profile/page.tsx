"use client";

import React, { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";

type Profile = { id: string; email: string; name?: string; createdAt?: string; updatedAt?: string };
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
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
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
  const [profileStatus, setProfileStatus] = useState<string | null>(null);
  const [profileError, setProfileError] = useState<string | null>(null);

  const [pwdForm, setPwdForm] = useState({ currentPassword: "", newPassword: "" });
  const [savingPassword, setSavingPassword] = useState(false);
  const [passwordStatus, setPasswordStatus] = useState<string | null>(null);
  const [passwordError, setPasswordError] = useState<string | null>(null);

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);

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
    setProfileStatus(null);
    setProfileError(null);
    try {
      const body = { name: nameInput };
      const res = await request<Profile>("/users/me", { method: "PATCH", body: JSON.stringify(body) });
      setProfile(res);
      setProfileStatus(t("profile.status.profileUpdated"));
    } catch (err: any) {
      setProfileError(err?.message || t("profile.errors.updateProfile"));
    } finally {
      setSavingProfile(false);
    }
  };

  const handlePasswordSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSavingPassword(true);
    setPasswordStatus(null);
    setPasswordError(null);
    try {
      await request<void>("/users/me/password", {
        method: "POST",
        body: JSON.stringify({ currentPassword: pwdForm.currentPassword, newPassword: pwdForm.newPassword }),
      });
      setPasswordStatus(t("profile.status.passwordUpdated"));
      setPwdForm({ currentPassword: "", newPassword: "" });
    } catch (err: any) {
      setPasswordError(err?.message || t("profile.errors.updatePassword"));
    } finally {
      setSavingPassword(false);
    }
  };

  return (
    <ProtectedShell title={t("profile.title")} description={t("profile.description")}>
      {loadError && <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{loadError}</div>}

      <div className="grid gap-6 lg:grid-cols-2">
        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-semibold uppercase tracking-wide text-slate-500">{t("profile.info")}</p>
              <h2 className="text-xl font-bold text-slate-900">{t("profile.userProfile")}</h2>
            </div>
            {profileStatus && !profileError && (
              <span className="rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">{t("profile.saved")}</span>
            )}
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
                className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
              <p className="text-xs text-slate-500">{t("profile.displayNameHint")}</p>
            </label>

            <div className="grid gap-2 text-sm text-slate-600 sm:grid-cols-2">
              <div className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2">
                <p className="text-xs uppercase tracking-wide text-slate-500">{t("profile.createdAt")}</p>
                <div className="font-semibold text-slate-800">
                  {loadingProfile ? <Skeleton className="h-4 w-24" /> : profile?.createdAt ? new Date(profile.createdAt).toLocaleString() : "—"}
                </div>
              </div>
              <div className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2">
                <p className="text-xs uppercase tracking-wide text-slate-500">{t("profile.updatedAt")}</p>
                <div className="font-semibold text-slate-800">
                  {loadingProfile ? <Skeleton className="h-4 w-24" /> : profile?.updatedAt ? new Date(profile.updatedAt).toLocaleString() : "—"}
                </div>
              </div>
            </div>

            {profileError && <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{profileError}</div>}
            {profileStatus && !profileError && (
              <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{profileStatus}</div>
            )}

            <div className="flex justify-end">
              <button
                type="submit"
                disabled={savingProfile}
                className="rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500 disabled:cursor-not-allowed disabled:opacity-70"
              >
                {savingProfile ? t("common.loading") : t("profile.saveProfile")}
              </button>
            </div>
          </form>
        </section>

        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-semibold uppercase tracking-wide text-slate-500">{t("profile.security")}</p>
              <h2 className="text-xl font-bold text-slate-900">{t("profile.changePassword")}</h2>
            </div>
            {passwordStatus && !passwordError && (
              <span className="rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">{t("profile.changed")}</span>
            )}
          </div>

          <form className="mt-4 space-y-4" onSubmit={handlePasswordSubmit}>
            <label className="block space-y-2">
              <span className="text-sm font-semibold text-slate-700">{t("profile.currentPassword")}</span>
              <input
                type="password"
                value={pwdForm.currentPassword}
                onChange={(e) => setPwdForm((f) => ({ ...f, currentPassword: e.target.value }))}
                required
                autoComplete="current-password"
                className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
            </label>

            <label className="block space-y-2">
              <span className="text-sm font-semibold text-slate-700">{t("profile.newPassword")}</span>
              <input
                type="password"
                value={pwdForm.newPassword}
                onChange={(e) => setPwdForm((f) => ({ ...f, newPassword: e.target.value }))}
                required
                minLength={6}
                autoComplete="new-password"
                className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
              <p className="text-xs text-slate-500">{t("profile.passwordHint")}</p>
            </label>

            {passwordError && <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{passwordError}</div>}
            {passwordStatus && !passwordError && (
              <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{passwordStatus}</div>
            )}

            <div className="flex justify-end">
              <button
                type="submit"
                disabled={savingPassword}
                className="rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-800 disabled:cursor-not-allowed disabled:opacity-70"
              >
                {savingPassword ? t("common.loading") : t("profile.updatePassword")}
              </button>
            </div>
          </form>
        </section>
      </div>
    </ProtectedShell>
  );
}
