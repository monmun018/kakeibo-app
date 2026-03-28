"use client";

import React, { FormEvent, KeyboardEvent, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { useI18n } from "../components/i18n-provider";

type AuthResponse = { accessToken: string; refreshToken?: string; tokenType?: string };
type ErrorEnvelope = { error?: { code?: string; message?: string; details?: unknown }; code?: string; message?: string };
type AuthMode = "login" | "register";
type Locale = "en" | "ja" | "vi";

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const EMAIL_KEY = "lastEmail";
const LANG_KEY = "lang";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

function extractErrorMessage(payload: unknown, t: (key: string) => string): string {
  if (!payload) return t("auth.requestFailedNoResponse");
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const envelope = payload as ErrorEnvelope;
    if (envelope.error) {
      const { code, message } = envelope.error;
      return [code, message].filter(Boolean).join(" — ") || t("auth.requestFailed");
    }
    if (envelope.message || envelope.code) {
      return [envelope.code, envelope.message].filter(Boolean).join(" — ");
    }
  }
  return t("auth.requestFailedCredentials");
}

function resolveLocale(value?: string | null): Locale {
  const short = (value || "").toLowerCase().slice(0, 2);
  if (short === "ja") return "ja";
  if (short === "vi") return "vi";
  return "en";
}

export default function LoginPage() {
  const { t } = useI18n();
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [mode, setMode] = useState<AuthMode>("login");
  const [preferredLang, setPreferredLang] = useState<Locale>("en");
  const [rememberEmail, setRememberEmail] = useState(true);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [status, setStatus] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [hasToken, setHasToken] = useState(false);

  useEffect(() => {
    if (typeof window === "undefined") return;
    const savedEmail = localStorage.getItem(EMAIL_KEY);
    const savedLang = localStorage.getItem(LANG_KEY);
    const savedToken = localStorage.getItem("accessToken");
    if (savedEmail) setEmail(savedEmail);
    if (savedLang === "en" || savedLang === "ja" || savedLang === "vi") {
      setPreferredLang(savedLang);
    } else {
      setPreferredLang(resolveLocale(navigator.language));
    }
    if (savedToken) setHasToken(true);
  }, []);

  useEffect(() => {
    if (hasToken) {
      router.replace("/transactions/new");
    }
  }, [hasToken, router]);

  const handleAuth = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setStatus(null);
    setError(null);

    const endpoint = API_BASE_URL;

    setIsSubmitting(true);
    try {
      const path = mode === "login" ? "/auth/login" : "/auth/register";
      const body =
        mode === "register"
          ? { email, password, locale: preferredLang }
          : { email, password };
      const response = await fetch(`${endpoint}${path}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });

      const text = await response.text();
      let payload: unknown = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }

      if (!response.ok) {
        throw new Error(extractErrorMessage(payload, t));
      }

      const auth = payload as AuthResponse;
      localStorage.setItem("accessToken", auth.accessToken);
      if (auth.refreshToken) localStorage.setItem("refreshToken", auth.refreshToken);
      localStorage.setItem(LANG_KEY, preferredLang);
      document.documentElement.lang = preferredLang;
      if (rememberEmail) {
        localStorage.setItem(EMAIL_KEY, email);
      } else {
        localStorage.removeItem(EMAIL_KEY);
      }
      setHasToken(true);
      setStatus(mode === "login" ? t("auth.signedIn") : t("auth.accountCreated"));
      setPassword("");
      router.replace("/transactions/new");
    } catch (err: any) {
      setError(err?.message || t("auth.requestFailed"));
    } finally {
      setIsSubmitting(false);
    }
  };

  const clearTokens = () => {
    localStorage.removeItem("accessToken");
    localStorage.removeItem("refreshToken");
    setHasToken(false);
    setError(null);
    setStatus(t("auth.clearedTokens"));
  };

  const languageLabels: Record<Locale, string> = {
    en: "English",
    ja: "日本語",
    vi: "Tiếng Việt",
  };

  const handleFormKeyDown = (event: KeyboardEvent<HTMLFormElement>) => {
    if (event.key !== "Enter") return;
    const target = event.target as HTMLElement;
    if (target.tagName === "TEXTAREA") return;
    event.preventDefault();
    if (isSubmitting) return;
    event.currentTarget.requestSubmit();
  };

  return (
    <main className="relative min-h-screen overflow-hidden bg-gradient-to-br from-slate-900 via-slate-800 to-slate-900 text-white">
      <div className="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_20%_20%,rgba(59,130,246,0.25),transparent_40%),radial-gradient(circle_at_80%_0%,rgba(16,185,129,0.2),transparent_35%),radial-gradient(circle_at_40%_80%,rgba(236,72,153,0.2),transparent_40%)]" />
      <div className="relative z-10 mx-auto flex min-h-screen max-w-6xl items-center justify-center px-4 py-10 sm:px-6">
        <section className="w-full max-w-md rounded-3xl border border-white/10 bg-white/5 p-6 shadow-2xl shadow-slate-900/50 backdrop-blur lg:p-8">
          <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wide text-slate-200">{mode === "login" ? t("auth.welcomeBack") : t("auth.createAccount")}</p>
              <h2 className="text-2xl font-bold">{mode === "login" ? t("auth.logIn") : t("auth.register")}</h2>
            </div>
            {status && <span className="rounded-full bg-emerald-200/20 px-3 py-1 text-xs font-semibold text-emerald-100 ring-1 ring-emerald-200/40">{t("auth.ready")}</span>}
          </div>

          <div className="mt-4 grid grid-cols-2 gap-3 rounded-2xl border border-white/10 bg-white/5 p-1">
            <button
              type="button"
              className={`rounded-xl px-4 py-2 text-sm font-semibold transition ${
                mode === "login" ? "bg-white text-slate-900 shadow" : "text-slate-200 hover:bg-white/10"
              }`}
              onClick={() => {
                setMode("login");
                setError(null);
                setStatus(null);
              }}
            >
              {t("auth.haveAccount")}
            </button>
            <button
              type="button"
              className={`rounded-xl px-4 py-2 text-sm font-semibold transition ${
                mode === "register" ? "bg-white text-slate-900 shadow" : "text-slate-200 hover:bg-white/10"
              }`}
              onClick={() => {
                setMode("register");
                setError(null);
                setStatus(null);
              }}
            >
              {t("auth.needAccount")}
            </button>
          </div>

          <form onSubmit={handleAuth} onKeyDown={handleFormKeyDown} className="mt-6 space-y-4">
            <label className="block space-y-2">
              <span className="text-sm font-semibold text-slate-100">{t("auth.email")}</span>
              <input
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="you@example.com"
                autoComplete="email"
                required
                className="w-full rounded-xl border border-white/20 bg-white/10 px-3 py-2 text-slate-50 shadow-sm outline-none transition focus:border-emerald-300/60 focus:ring-2 focus:ring-emerald-200/40"
              />
            </label>

            <label className="block space-y-2">
              <span className="text-sm font-semibold text-slate-100">{t("auth.password")}</span>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                autoComplete={mode === "login" ? "current-password" : "new-password"}
                required
                className="w-full rounded-xl border border-white/20 bg-white/10 px-3 py-2 text-slate-50 shadow-sm outline-none transition focus:border-emerald-300/60 focus:ring-2 focus:ring-emerald-200/40"
              />
            </label>

            {mode === "register" && (
              <label className="block space-y-2">
                <span className="text-sm font-semibold text-slate-100">{t("common.language")}</span>
                <select
                  value={preferredLang}
                  onChange={(e) => setPreferredLang(resolveLocale(e.target.value))}
                  className="w-full rounded-xl border border-white/20 bg-white/10 px-3 py-2 text-slate-50 shadow-sm outline-none transition focus:border-emerald-300/60 focus:ring-2 focus:ring-emerald-200/40"
                >
                  {(["en", "ja", "vi"] as Locale[]).map((lang) => (
                    <option key={lang} value={lang} className="bg-slate-900 text-slate-100">
                      {languageLabels[lang]}
                    </option>
                  ))}
                </select>
                <p className="text-xs text-slate-300">{t("auth.languageHint")}</p>
              </label>
            )}

            <div className="flex flex-wrap items-center justify-between gap-3">
              <label className="inline-flex items-center gap-2 text-sm text-slate-200">
                <input
                  type="checkbox"
                  checked={rememberEmail}
                  onChange={(e) => setRememberEmail(e.target.checked)}
                  className="h-4 w-4 rounded border-white/50 bg-transparent text-emerald-400 focus:ring-emerald-300"
                />
                {t("auth.rememberEmail")}
              </label>
              {hasToken && (
                <button type="button" className="text-sm font-semibold text-slate-200 hover:text-white" onClick={clearTokens}>
                  {t("auth.clearTokens")}
                </button>
              )}
            </div>

            {error && <div className="rounded-xl border border-rose-300/70 bg-rose-500/20 px-3 py-2 text-sm text-rose-50">{error}</div>}
            {status && !error && <div className="rounded-xl border border-emerald-300/70 bg-emerald-500/20 px-3 py-2 text-sm text-emerald-50">{status}</div>}

            <button
              type="submit"
              className="w-full rounded-xl bg-emerald-400 px-4 py-3 text-center text-slate-900 shadow-lg shadow-emerald-900/30 transition hover:bg-emerald-300 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-emerald-200 disabled:cursor-not-allowed disabled:opacity-70"
              disabled={isSubmitting}
            >
              {isSubmitting ? (mode === "login" ? t("auth.signingIn") : t("auth.creatingAccount")) : mode === "login" ? t("auth.logIn") : t("auth.register")}
            </button>
          </form>
          <p className="mt-6 text-center text-xs font-medium tracking-wide text-slate-300">{t("auth.developedBy")}</p>
        </section>
      </div>
    </main>
  );
}
