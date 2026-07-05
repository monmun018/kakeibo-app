"use client";

import React, { FormEvent, KeyboardEvent, useEffect, useRef, useState } from "react";
import { Noto_Sans_JP, Plus_Jakarta_Sans } from "next/font/google";
import { useRouter } from "next/navigation";
import { useI18n } from "../components/i18n-provider";
import { clearLegacyTokenStorage, persistAuth, refreshAuth } from "../lib/auth-client";

type AuthResponse = { accessToken: string; tokenType?: string };
type ErrorEnvelope = { error?: { code?: string; message?: string; details?: unknown }; code?: string; message?: string };
type AuthMode = "login" | "register";

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
});

const notoSansJp = Noto_Sans_JP({
  subsets: ["latin"],
  weight: ["400", "500", "700"],
});

const GOOGLE_SCRIPT_ID = "google-identity-services";

declare global {
  interface Window {
    google?: {
      accounts: {
        id: {
          initialize: (options: {
            client_id: string;
            callback: (response: { credential?: string }) => void;
            ux_mode?: "popup";
          }) => void;
          renderButton: (
            parent: HTMLElement,
            options: {
              type?: "standard";
              theme?: "outline" | "filled_blue" | "filled_black";
              text?: string;
              shape?: "rectangular" | "pill";
              size?: "large" | "medium" | "small";
              logo_alignment?: "left" | "center";
              width?: number;
            },
          ) => void;
        };
      };
    };
  }
}

let googleScriptPromise: Promise<void> | null = null;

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

function loadGoogleScript(): Promise<void> {
  if (typeof window === "undefined") return Promise.resolve();
  if (window.google?.accounts?.id) return Promise.resolve();
  if (googleScriptPromise) return googleScriptPromise;

  googleScriptPromise = new Promise<void>((resolve, reject) => {
    const existing = document.getElementById(GOOGLE_SCRIPT_ID) as HTMLScriptElement | null;
    if (existing) {
      existing.addEventListener("load", () => resolve(), { once: true });
      existing.addEventListener("error", () => reject(new Error("Failed to load Google Identity Services")), { once: true });
      return;
    }

    const script = document.createElement("script");
    script.id = GOOGLE_SCRIPT_ID;
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.defer = true;
    script.onload = () => resolve();
    script.onerror = () => reject(new Error("Failed to load Google Identity Services"));
    document.head.appendChild(script);
  });

  return googleScriptPromise;
}

function BrandMark() {
  return (
    <span className="inline-flex h-7 w-7 items-center justify-center rounded-[10px] bg-[linear-gradient(180deg,#3466f6_0%,#2854e8_100%)] shadow-[0_10px_20px_rgba(40,84,232,0.16)]">
      <svg viewBox="0 0 20 20" className="h-4 w-4 fill-white" aria-hidden="true">
        <path d="M4 3.5h4.2v5.1L13 3.5h3.2l-5.1 5.2 5.4 7.8h-3.5L9.2 10.8 8.2 11.9v4.6H4z" />
      </svg>
    </span>
  );
}

export default function LoginPage() {
  const { lang, setLang, t } = useI18n();
  const router = useRouter();
  const googleButtonRef = useRef<HTMLDivElement | null>(null);
  const [email, setEmail] = useState("");
  const [registerContact, setRegisterContact] = useState("");
  const [password, setPassword] = useState("");
  const [firstName, setFirstName] = useState("");
  const [lastName, setLastName] = useState("");
  const [birthDay, setBirthDay] = useState("");
  const [birthMonth, setBirthMonth] = useState("");
  const [birthYear, setBirthYear] = useState("");
  const [gender, setGender] = useState("");
  const [mode, setMode] = useState<AuthMode>("login");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showPassword, setShowPassword] = useState(false);
  const [hasToken, setHasToken] = useState(false);
  const [googleReady, setGoogleReady] = useState(false);
  const [isGoogleSubmitting, setIsGoogleSubmitting] = useState(false);
  const googleClientId = (process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ?? "").trim();

  const resetRegisterUi = () => {
    setError(null);
    setShowPassword(false);
    setRegisterContact("");
  };

  const switchToLogin = () => {
    setMode("login");
    resetRegisterUi();
  };

  useEffect(() => {
    if (typeof window === "undefined") return;
    clearLegacyTokenStorage();
    let cancelled = false;
    const restoreSession = async () => {
      const result = await refreshAuth();
      if (!cancelled && result === "authenticated") setHasToken(true);
    };
    void restoreSession();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (hasToken) {
      router.replace("/transactions/new");
    }
  }, [hasToken, router]);

  useEffect(() => {
    if (mode !== "login" || !googleClientId || !googleButtonRef.current) return;

    let cancelled = false;

    const initializeGoogle = async () => {
      try {
        await loadGoogleScript();
        if (cancelled || !window.google?.accounts?.id || !googleButtonRef.current) return;
        window.google.accounts.id.initialize({
          client_id: googleClientId,
          callback: async ({ credential }) => {
            if (!credential) {
              setError(t("auth.googleFailed"));
              return;
            }
            setError(null);
            setIsGoogleSubmitting(true);
            try {
              const response = await fetch(`${API_BASE_URL}/auth/google`, {
                method: "POST",
                credentials: "include",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ idToken: credential, locale: lang }),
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
              persistAuth(auth);
              setHasToken(true);
              router.replace("/transactions/new");
            } catch (err: any) {
              setError(err?.message || t("auth.googleFailed"));
            } finally {
              setIsGoogleSubmitting(false);
            }
          },
          ux_mode: "popup",
        });
        requestAnimationFrame(() => {
          if (cancelled || !googleButtonRef.current || !window.google?.accounts?.id) return;
          const googleButtonWidth = Math.max(214, Math.round(googleButtonRef.current.getBoundingClientRect().width));
          googleButtonRef.current.innerHTML = "";
          window.google.accounts.id.renderButton(googleButtonRef.current, {
            type: "standard",
            theme: "outline",
            text: "continue_with",
            shape: "pill",
            size: "large",
            logo_alignment: "left",
            width: googleButtonWidth,
          });
          setGoogleReady(true);
        });
      } catch (err: any) {
        if (!cancelled) {
          setGoogleReady(false);
          setError((current) => current ?? err?.message ?? t("auth.googleFailed"));
        }
      }
    };

    setGoogleReady(false);
    initializeGoogle();

    return () => {
      cancelled = true;
    };
  }, [googleClientId, lang, mode, router, t]);

  const handleAuth = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError(null);

    const endpoint = API_BASE_URL;

    setIsSubmitting(true);
    try {
      const path = mode === "login" ? "/auth/login" : "/auth/register";
      const body =
        mode === "register"
          ? {
              email: registerContact,
              password,
              locale: lang,
              firstName,
              lastName,
              phone: registerContact,
              birthDay,
              birthMonth,
              birthYear,
              gender,
            }
          : { email, password };
      const response = await fetch(`${endpoint}${path}`, {
        method: "POST",
        credentials: "include",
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
      persistAuth(auth);
      setHasToken(true);
      setPassword("");
      router.replace("/transactions/new");
    } catch (err: any) {
      setError(err?.message || t("auth.requestFailed"));
    } finally {
      setIsSubmitting(false);
    }
  };

  const languageLabels = {
    en: "English",
    ja: "日本語",
    vi: "Tiếng Việt",
  } as const;
  const languageOptions = Object.keys(languageLabels) as Array<keyof typeof languageLabels>;
  const birthDays = Array.from({ length: 31 }, (_, index) => String(index + 1));
  const birthMonths = Array.from({ length: 12 }, (_, index) => String(index + 1));
  const currentYear = new Date().getFullYear();
  const birthYears = Array.from({ length: 100 }, (_, index) => String(currentYear - index));
  const genderOptions = [
    { value: "female", label: t("auth.genderFemale") },
    { value: "male", label: t("auth.genderMale") },
    { value: "other", label: t("auth.genderOther") },
  ];
  const authSubtitle = mode === "login" ? t("auth.loginSubtitle") : t("auth.registerSubtitle");

  const handleFormKeyDown = (event: KeyboardEvent<HTMLFormElement>) => {
    if (event.key !== "Enter") return;
    const target = event.target as HTMLElement;
    if (target.tagName === "TEXTAREA") return;
    event.preventDefault();
    if (isSubmitting) return;
    event.currentTarget.requestSubmit();
  };

  return (
    <main className="min-h-screen bg-[linear-gradient(180deg,#fbfcfe_0%,#f5f7fb_100%)] text-slate-900">
      <div className="mx-auto flex min-h-screen max-w-5xl flex-col items-center justify-center px-4 py-12 sm:px-6">
        <section className={`w-full max-w-[520px] ${lang === "ja" ? notoSansJp.className : plusJakartaSans.className}`}>
          <div className="overflow-hidden rounded-[24px] border border-slate-200 bg-white shadow-[0_18px_42px_rgba(15,23,42,0.08)]">
            <div className="space-y-6 px-10 pb-8 pt-7">
              <div className="inline-flex items-center gap-3">
                <BrandMark />
                <span className="text-[15px] font-bold tracking-[-0.01em] text-slate-900">Kakeibo</span>
              </div>

              <header>
                <h1 className="text-[clamp(34px,4vw,40px)] font-semibold leading-[1.04] tracking-[-0.03em] text-slate-900">
                  {mode === "login" ? t("auth.logIn") : t("auth.register")}
                </h1>
                <p className="mt-2 text-sm leading-6 text-slate-500">{authSubtitle}</p>
              </header>

              <form onSubmit={handleAuth} onKeyDown={handleFormKeyDown} className="space-y-4">
            {mode === "register" && (
              <div className="grid gap-[18px] sm:grid-cols-2">
                <label className="block space-y-2">
                  <span className="text-sm font-semibold text-slate-800">{t("auth.lastName")}</span>
                  <input
                    type="text"
                    value={lastName}
                    onChange={(e) => setLastName(e.target.value)}
                    placeholder={t("auth.lastNamePlaceholder")}
                    autoComplete="family-name"
                    required
                    className="w-full rounded-2xl border border-slate-300/70 bg-white px-[18px] py-4 text-slate-900 shadow-sm outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                  />
                </label>

                <label className="block space-y-2">
                  <span className="text-sm font-semibold text-slate-800">{t("auth.firstName")}</span>
                  <input
                    type="text"
                    value={firstName}
                    onChange={(e) => setFirstName(e.target.value)}
                    placeholder={t("auth.firstNamePlaceholder")}
                    autoComplete="given-name"
                    required
                    className="w-full rounded-2xl border border-slate-300/70 bg-white px-[18px] py-4 text-slate-900 shadow-sm outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                  />
                </label>
              </div>
            )}

            {mode === "register" && (
              <div className="space-y-2">
                <span className="block text-sm font-semibold text-slate-800">{t("auth.birthDate")}</span>
                <div className="grid gap-3 sm:grid-cols-3">
                  <select
                    value={birthDay}
                    onChange={(e) => setBirthDay(e.target.value)}
                    required
                    className="min-h-14 rounded-2xl border border-slate-300/70 bg-white px-4 py-3 text-slate-900 outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                  >
                    <option value="">{t("auth.birthDay")}</option>
                    {birthDays.map((day) => (
                      <option key={day} value={day}>
                        {day}
                      </option>
                    ))}
                  </select>

                  <select
                    value={birthMonth}
                    onChange={(e) => setBirthMonth(e.target.value)}
                    required
                    className="min-h-14 rounded-2xl border border-slate-300/70 bg-white px-4 py-3 text-slate-900 outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                  >
                    <option value="">{t("auth.birthMonth")}</option>
                    {birthMonths.map((month) => (
                      <option key={month} value={month}>
                        {month}
                      </option>
                    ))}
                  </select>

                  <select
                    value={birthYear}
                    onChange={(e) => setBirthYear(e.target.value)}
                    required
                    className="min-h-14 rounded-2xl border border-slate-300/70 bg-white px-4 py-3 text-slate-900 outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                  >
                    <option value="">{t("auth.birthYear")}</option>
                    {birthYears.map((year) => (
                      <option key={year} value={year}>
                        {year}
                      </option>
                    ))}
                  </select>
                </div>
              </div>
            )}

            {mode === "register" && (
              <label className="block space-y-2">
                <span className="text-sm font-semibold text-slate-800">{t("auth.gender")}</span>
                <select
                  value={gender}
                  onChange={(e) => setGender(e.target.value)}
                  required
                  className="min-h-14 w-full rounded-2xl border border-slate-300/70 bg-white px-4 py-3 text-slate-900 outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                >
                  <option value="">{t("auth.genderPlaceholder")}</option>
                  {genderOptions.map((option) => (
                    <option key={option.value} value={option.value}>
                      {option.label}
                    </option>
                  ))}
                </select>
              </label>
            )}

            {mode === "register" && (
              <label className="block space-y-2">
                <span className="text-sm font-semibold text-slate-800">{t("auth.phoneOrEmail")}</span>
                <input
                  type="text"
                  value={registerContact}
                  onChange={(e) => setRegisterContact(e.target.value)}
                  placeholder={t("auth.phoneOrEmailPlaceholder")}
                  autoComplete="email"
                  required
                  className="w-full rounded-2xl border border-slate-300/70 bg-white px-[18px] py-4 text-slate-900 shadow-sm outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                />
              </label>
            )}

            {mode === "login" && (
              <label className="block space-y-2">
                <span className="text-sm font-semibold text-slate-800">{t("auth.email")}</span>
                <input
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  autoComplete="email"
                  required
                  className="w-full rounded-2xl border border-slate-300/70 bg-white px-[18px] py-4 text-slate-900 shadow-sm outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                />
              </label>
            )}

            <label className="block space-y-2">
              <span className="flex items-center justify-between gap-3">
                <span className="text-sm font-semibold text-slate-800">{t("auth.password")}</span>
                {mode === "login" && (
                  <a href="#" className="text-[13px] font-bold text-[var(--brand)] transition hover:text-[var(--brand-strong)]">
                    {t("auth.forgotPassword")}
                  </a>
                )}
              </span>
              <span className="grid min-h-14 grid-cols-[minmax(0,1fr)_auto] items-center gap-2 rounded-2xl border border-slate-300/70 bg-white pr-3 shadow-sm transition focus-within:border-[rgba(40,84,232,0.48)] focus-within:ring-4 focus-within:ring-[rgba(40,84,232,0.12)]">
                <input
                  type={showPassword ? "text" : "password"}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  autoComplete={mode === "login" ? "current-password" : "new-password"}
                  required
                  className="min-h-[54px] rounded-2xl border-0 bg-transparent px-[18px] py-4 text-slate-900 outline-none"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((value) => !value)}
                  aria-label={showPassword ? t("auth.hidePassword") : t("auth.showPassword")}
                  className="inline-grid h-8 w-8 place-items-center rounded-full border border-slate-300/70 bg-slate-50 text-slate-600 transition hover:bg-slate-100"
                >
                  <svg viewBox="0 0 24 24" className="h-4 w-4" fill="none" aria-hidden="true">
                    <path
                      d="M2.5 12s3.5-6 9.5-6 9.5 6 9.5 6-3.5 6-9.5 6-9.5-6-9.5-6Z"
                      stroke="currentColor"
                      strokeWidth="1.8"
                      strokeLinejoin="round"
                    />
                    <circle cx="12" cy="12" r="3" stroke="currentColor" strokeWidth="1.8" />
                  </svg>
                </button>
              </span>
            </label>

            {error && <div className="rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}

            <button
              type="submit"
              className="w-full rounded-[18px] bg-[linear-gradient(180deg,#3466f6_0%,#2854e8_100%)] px-4 py-4 text-center text-white shadow-[0_12px_24px_rgba(40,84,232,0.18)] transition hover:brightness-[1.03] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] disabled:cursor-not-allowed disabled:opacity-70"
              disabled={isSubmitting || isGoogleSubmitting}
            >
              {isSubmitting ? (mode === "login" ? t("auth.signingIn") : t("auth.creatingAccount")) : mode === "login" ? t("auth.logIn") : t("auth.register")}
            </button>

            {mode === "login" && (
              <>
                <div className="space-y-3">
                  <button
                    type="button"
                    onClick={() => {
                      setMode("register");
                      resetRegisterUi();
                    }}
                    className="flex min-h-[44px] w-full items-center justify-center rounded-full border border-[rgba(40,84,232,0.42)] bg-white px-4 py-2.5 text-center text-[15px] font-semibold text-[var(--brand)] transition hover:border-[rgba(23,55,184,0.46)] hover:text-[var(--brand-strong)]"
                  >
                    {t("auth.createAccountAction")}
                  </button>

                  {googleClientId ? (
                    <div
                      ref={googleButtonRef}
                      className={`flex min-h-[44px] w-full items-center justify-center overflow-hidden ${googleReady ? "" : "rounded-full border border-slate-200 bg-slate-50"}`}
                    />
                  ) : null}
                </div>
              </>
            )}

            {mode === "register" && (
              <div className="flex items-center justify-center gap-2 text-center text-[13px]">
                <span className="text-slate-500">{t("auth.haveAccount")}</span>
                <button
                  type="button"
                  onClick={switchToLogin}
                  className="font-bold text-[var(--brand)] transition hover:text-[var(--brand-strong)]"
                >
                  {t("auth.backToLoginAction")}
                </button>
              </div>
            )}
              </form>
            </div>

            <footer className="border-t border-slate-200 px-10 py-5">
              <div className="flex flex-wrap items-center justify-center gap-3 text-[13px] text-slate-500">
                <span className="font-semibold">{t("common.language")}:</span>
                <div
                  role="group"
                  aria-label={t("common.language")}
                  className="inline-flex rounded-full border border-slate-200 bg-white p-1 shadow-sm"
                >
                  {languageOptions.map((locale) => {
                    const active = locale === lang;
                    return (
                      <button
                        key={locale}
                        type="button"
                        onClick={() => setLang(locale)}
                        aria-pressed={active}
                        className={`rounded-full px-3 py-1.5 text-[13px] font-medium transition ${
                          active
                            ? "bg-[var(--brand)] text-white shadow-sm"
                            : "text-slate-500 hover:text-slate-900"
                        }`}
                      >
                        {languageLabels[locale]}
                      </button>
                    );
                  })}
                </div>
              </div>
            </footer>
          </div>
        </section>
      </div>
    </main>
  );
}
