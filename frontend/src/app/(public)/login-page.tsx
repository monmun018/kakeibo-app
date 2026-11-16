"use client";

import React, { FormEvent, KeyboardEvent, useCallback, useRef, useState } from "react";
import { ChevronDown, Eye, EyeOff, Globe } from "lucide-react";
import { navigateToAuthenticatedApp } from "../../lib/bff-navigation";
import { useI18n } from "../../components/i18n-provider";
import type { Locale } from "../../i18n/translations";
import { ApiRequestError, apiRequestError, localizedFetch } from "../../lib/api-error";
import { clearQueryCache } from "../../lib/query-client";

type AuthResponse = { authenticated: true };
type AuthMode = "login" | "register";
type AuthFeedback =
  | { kind: "email-already-registered" }
  | { kind: "invalid-credentials" }
  | { kind: "rate-limited"; retryAfterSeconds: number }
  | { kind: "google-failed" }
  | { kind: "network"; retry: "password" | "google" }
  | { kind: "validation"; title: string; description: string }
  | { kind: "generic" };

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

async function readResponsePayload(response: Response) {
  const text = await response.text();
  if (!text) return null;
  try {
    return JSON.parse(text) as unknown;
  } catch {
    return text;
  }
}

function toAuthFeedback(error: unknown, retry: "password" | "google"): AuthFeedback {
  if (!(error instanceof ApiRequestError)) return { kind: "generic" };
  switch (error.code) {
    case "AUTH_EMAIL_ALREADY_REGISTERED":
      return { kind: "email-already-registered" };
    case "AUTH_INVALID_CREDENTIALS":
      return { kind: "invalid-credentials" };
    case "AUTH_RATE_LIMITED": {
      const value = error.details.retryAfterSeconds;
      return {
        kind: "rate-limited",
        retryAfterSeconds:
          typeof value === "number" && Number.isFinite(value) && value > 0 ? Math.ceil(value) : 600,
      };
    }
    case "AUTH_GOOGLE_FAILED":
      return { kind: "google-failed" };
    case "NETWORK_ERROR":
      return { kind: "network", retry };
    case "VALIDATION_ERROR":
      return { kind: "validation", title: error.title, description: error.description };
    default:
      return { kind: "generic" };
  }
}

function loadGoogleScript(): Promise<void> {
  if (typeof window === "undefined") return Promise.resolve();
  if (window.google?.accounts?.id) return Promise.resolve();
  if (googleScriptPromise) return googleScriptPromise;

  googleScriptPromise = new Promise<void>((resolve, reject) => {
    const existing = document.getElementById(GOOGLE_SCRIPT_ID) as HTMLScriptElement | null;
    if (existing) {
      existing.addEventListener("load", () => resolve(), { once: true });
      existing.addEventListener("error", () => reject(new Error("Failed to load Google Identity Services")), {
        once: true,
      });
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

interface LoginPageProps {
  googleClientId?: string;
}

export default function LoginPage({ googleClientId: propGoogleClientId }: LoginPageProps = {}) {
  const { lang, setLang, t } = useI18n();
  const googleButtonRef = useRef<HTMLDivElement | null>(null);
  const googleAuthLockedRef = useRef(false);
  const alertRef = useRef<HTMLDivElement | null>(null);
  const formRef = useRef<HTMLFormElement | null>(null);
  const registrationEmailRef = useRef<HTMLInputElement | null>(null);
  const passwordRef = useRef<HTMLInputElement | null>(null);
  const trustedDeviceRef = useRef<HTMLInputElement | null>(null);
  const [email, setEmail] = useState("");
  const [registerEmail, setRegisterEmail] = useState("");
  const [password, setPassword] = useState("");
  const [firstName, setFirstName] = useState("");
  const [lastName, setLastName] = useState("");
  const [mode, setMode] = useState<AuthMode>("login");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<AuthFeedback | null>(null);
  const [showPassword, setShowPassword] = useState(false);
  const [googleReady, setGoogleReady] = useState(false);
  const [isGoogleSubmitting, setIsGoogleSubmitting] = useState(false);
  const [googleRetryVersion, setGoogleRetryVersion] = useState(0);
  const googleClientId = (
    propGoogleClientId ??
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ??
    ""
  ).trim();

  const resetRegisterUi = () => {
    setFeedback(null);
    setShowPassword(false);
    setRegisterEmail("");
  };

  const attachAlertRef = useCallback(
    (node: HTMLDivElement | null) => {
      alertRef.current = node;
      if (!node || !feedback) return;
      const frame = requestAnimationFrame(() => node.focus());
      return () => cancelAnimationFrame(frame);
    },
    [feedback],
  );

  const switchToLogin = () => {
    setMode("login");
    resetRegisterUi();
  };

  const attachGoogleButtonRef = useCallback(
    (node: HTMLDivElement | null) => {
      googleButtonRef.current = node;
      if (!node || mode !== "login" || !googleClientId) return;

      let cancelled = false;

      const initializeGoogle = async () => {
        try {
          await loadGoogleScript();
          if (cancelled || !window.google?.accounts?.id || !googleButtonRef.current) return;
          window.google.accounts.id.initialize({
            client_id: googleClientId,
            callback: async ({ credential }) => {
              if (!credential) {
                setFeedback({ kind: "google-failed" });
                return;
              }
              if (googleAuthLockedRef.current) return;
              googleAuthLockedRef.current = true;
              setFeedback(null);
              setIsGoogleSubmitting(true);
              try {
                const response = await localizedFetch(t, "/api/auth/google", {
                  method: "POST",
                  credentials: "include",
                  headers: { "Content-Type": "application/json" },
                  body: JSON.stringify({
                    idToken: credential,
                    locale: lang,
                    trustedDevice: trustedDeviceRef.current?.checked ?? false,
                  }),
                });

                const payload = await readResponsePayload(response);

                if (!response.ok) {
                  throw apiRequestError(payload, t);
                }

                const auth = payload as Partial<AuthResponse>;
                if (auth.authenticated !== true) throw new Error(t("auth.requestFailed"));
                clearQueryCache();
                navigateToAuthenticatedApp();
              } catch (error: unknown) {
                googleAuthLockedRef.current = false;
                setFeedback(toAuthFeedback(error, "google"));
              } finally {
                setIsGoogleSubmitting(false);
              }
            },
            ux_mode: "popup",
          });
          requestAnimationFrame(() => {
            if (cancelled || !googleButtonRef.current || !window.google?.accounts?.id) return;
            const googleButtonWidth = Math.max(
              214,
              Math.round(googleButtonRef.current.getBoundingClientRect().width),
            );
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
        } catch {
          if (!cancelled) {
            setGoogleReady(false);
            setFeedback((current) => current ?? { kind: "network", retry: "google" });
          }
        }
      };

      setGoogleReady(false);
      void initializeGoogle();

      return () => {
        cancelled = true;
      };
    },
    [googleClientId, lang, mode, t],
  );

  const handleAuth = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setFeedback(null);

    setIsSubmitting(true);
    try {
      const path = mode === "login" ? "/api/auth/login" : "/api/auth/register";
      const body =
        mode === "register"
          ? {
              email: registerEmail,
              name: [firstName, lastName]
                .map((part) => part.trim())
                .filter(Boolean)
                .join(" "),
              password,
              locale: lang,
            }
          : { email, password, trustedDevice: trustedDeviceRef.current?.checked ?? false };
      const response = await localizedFetch(t, path, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });

      const payload = await readResponsePayload(response);

      if (!response.ok) {
        throw apiRequestError(payload, t);
      }

      const auth = payload as Partial<AuthResponse>;
      if (auth.authenticated !== true) throw new Error(t("auth.requestFailed"));
      clearQueryCache();
      setPassword("");
      navigateToAuthenticatedApp();
    } catch (error: unknown) {
      setFeedback(toAuthFeedback(error, "password"));
    } finally {
      setIsSubmitting(false);
    }
  };

  const logInFromDuplicate = () => {
    setEmail(registerEmail);
    setPassword("");
    setFeedback(null);
    setMode("login");
    requestAnimationFrame(() => passwordRef.current?.focus());
  };

  const useAnotherEmail = () => {
    setFeedback(null);
    requestAnimationFrame(() => {
      registrationEmailRef.current?.focus();
      registrationEmailRef.current?.select();
    });
  };

  const retryNetwork = () => {
    if (feedback?.kind !== "network") return;
    const retry = feedback.retry;
    setFeedback(null);
    if (retry === "password") {
      formRef.current?.requestSubmit();
      return;
    }
    googleAuthLockedRef.current = false;
    googleScriptPromise = null;
    setGoogleRetryVersion((version) => version + 1);
  };

  const clearRelatedFeedback = () =>
    setFeedback((current) => {
      if (!current || current.kind === "google-failed") return current;
      return null;
    });

  const languageLabels = {
    en: "English",
    ja: "日本語",
    vi: "Tiếng Việt",
  } as const;
  const languageOptions = Object.keys(languageLabels) as Array<keyof typeof languageLabels>;
  const authSubtitle = mode === "login" ? t("auth.loginSubtitle") : t("auth.registerSubtitle");
  const feedbackCopy = (() => {
    if (!feedback) return null;
    switch (feedback.kind) {
      case "email-already-registered":
        return {
          title: t("auth.feedback.emailAlreadyRegistered.title"),
          description: t("auth.feedback.emailAlreadyRegistered.description"),
        };
      case "invalid-credentials":
        return {
          title: t("auth.feedback.invalidCredentials.title"),
          description: t("auth.feedback.invalidCredentials.description"),
        };
      case "rate-limited":
        return {
          title: t("auth.feedback.rateLimited.title"),
          description: t("auth.feedback.rateLimited.description", {
            minutes: Math.max(1, Math.ceil(feedback.retryAfterSeconds / 60)),
          }),
        };
      case "google-failed":
        return {
          title: t("auth.feedback.googleFailed.title"),
          description: t("auth.feedback.googleFailed.description"),
        };
      case "network":
        return {
          title: t("apiErrors.codes.NETWORK_ERROR.title"),
          description: t("apiErrors.codes.NETWORK_ERROR.description"),
        };
      case "validation":
        return { title: feedback.title, description: feedback.description };
      case "generic":
        return { title: t("apiErrors.fallback.title"), description: t("apiErrors.fallback.description") };
    }
  })();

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
      <div className="public-page-shell mx-auto flex min-h-screen max-w-5xl flex-col items-center justify-center">
        <section className="w-full max-w-[520px] font-sans">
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
                <p className="mt-2 min-h-[48px] text-sm leading-6 text-slate-500">{authSubtitle}</p>
              </header>

              <form ref={formRef} onSubmit={handleAuth} onKeyDown={handleFormKeyDown} className="space-y-4">
                {mode === "register" && (
                  <div className="grid gap-[18px] sm:grid-cols-2">
                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-800">{t("auth.lastName")}</span>
                      <input
                        type="text"
                        value={lastName}
                        onChange={(e) => {
                          setLastName(e.target.value);
                          clearRelatedFeedback();
                        }}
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
                        onChange={(e) => {
                          setFirstName(e.target.value);
                          clearRelatedFeedback();
                        }}
                        placeholder={t("auth.firstNamePlaceholder")}
                        autoComplete="given-name"
                        required
                        className="w-full rounded-2xl border border-slate-300/70 bg-white px-[18px] py-4 text-slate-900 shadow-sm outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                      />
                    </label>
                  </div>
                )}

                {mode === "register" && (
                  <label className="block space-y-2">
                    <span className="text-sm font-semibold text-slate-800">{t("auth.email")}</span>
                    <input
                      ref={registrationEmailRef}
                      type="email"
                      value={registerEmail}
                      onChange={(e) => {
                        setRegisterEmail(e.target.value);
                        clearRelatedFeedback();
                      }}
                      placeholder="you@example.com"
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
                      onChange={(e) => {
                        setEmail(e.target.value);
                        clearRelatedFeedback();
                      }}
                      placeholder="you@example.com"
                      autoComplete="email"
                      required
                      className="w-full rounded-2xl border border-slate-300/70 bg-white px-[18px] py-4 text-slate-900 shadow-sm outline-none transition focus:border-[rgba(40,84,232,0.48)] focus:ring-4 focus:ring-[rgba(40,84,232,0.12)]"
                    />
                  </label>
                )}

                <label className="block space-y-2">
                  <span className="flex items-center gap-3">
                    <span className="text-sm font-semibold text-slate-800">{t("auth.password")}</span>
                  </span>
                  <span className="grid min-h-14 grid-cols-[minmax(0,1fr)_auto] items-center gap-2 rounded-2xl border border-slate-300/70 bg-white pr-3 shadow-sm transition focus-within:border-[rgba(40,84,232,0.48)] focus-within:ring-4 focus-within:ring-[rgba(40,84,232,0.12)]">
                    <input
                      ref={passwordRef}
                      type={showPassword ? "text" : "password"}
                      value={password}
                      onChange={(e) => {
                        setPassword(e.target.value);
                        clearRelatedFeedback();
                      }}
                      placeholder="••••••••"
                      autoComplete={mode === "login" ? "current-password" : "new-password"}
                      required
                      minLength={mode === "register" ? 6 : undefined}
                      className="min-h-[54px] rounded-2xl border-0 bg-transparent px-[18px] py-4 text-slate-900 outline-none"
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword((value) => !value)}
                      aria-label={showPassword ? t("auth.hidePassword") : t("auth.showPassword")}
                      className="inline-grid h-11 w-11 place-items-center rounded-full border border-slate-300/70 bg-slate-50 text-slate-600 transition hover:bg-slate-100 hover:text-slate-900 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)]"
                    >
                      {showPassword ? (
                        <EyeOff className="h-4 w-4" aria-hidden="true" />
                      ) : (
                        <Eye className="h-4 w-4" aria-hidden="true" />
                      )}
                    </button>
                  </span>
                  {mode === "register" && (
                    <span className="block text-sm leading-6 text-slate-500">{t("auth.passwordHint")}</span>
                  )}
                </label>

                {mode === "login" && (
                  <label className="flex cursor-pointer items-start gap-3 text-sm text-slate-700">
                    <input
                      ref={trustedDeviceRef}
                      type="checkbox"
                      aria-labelledby="trust-this-browser-label"
                      aria-describedby="trust-this-browser-description"
                      disabled={isSubmitting || isGoogleSubmitting}
                      className="mt-0.5 h-4 w-4 shrink-0 accent-[var(--brand)]"
                    />
                    <span>
                      <span id="trust-this-browser-label" className="font-semibold">{t("auth.trustBrowser")}</span>
                      <span id="trust-this-browser-description" className="mt-1 block text-slate-500">
                        {t("auth.trustBrowserHint")}
                      </span>
                    </span>
                  </label>
                )}

                {feedback && feedbackCopy && (
                  <div
                    ref={attachAlertRef}
                    role="alert"
                    aria-live="assertive"
                    aria-atomic="true"
                    tabIndex={-1}
                    className="rounded-2xl border border-rose-200 bg-rose-50 px-4 py-4 text-rose-950 outline-none focus-visible:ring-2 focus-visible:ring-rose-400"
                  >
                    <p className="text-sm font-bold">{feedbackCopy.title}</p>
                    <p className="mt-1 text-sm leading-6 text-rose-800">{feedbackCopy.description}</p>
                    {feedback.kind === "email-already-registered" && (
                      <div className="mt-3 flex flex-wrap gap-2">
                        <button
                          type="button"
                          onClick={logInFromDuplicate}
                          className="rounded-full bg-rose-700 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-800"
                        >
                          {t("auth.feedback.emailAlreadyRegistered.logIn")}
                        </button>
                        <button
                          type="button"
                          onClick={useAnotherEmail}
                          className="rounded-full border border-rose-300 bg-white px-4 py-2 text-sm font-semibold text-rose-800 hover:bg-rose-100"
                        >
                          {t("auth.feedback.emailAlreadyRegistered.useAnotherEmail")}
                        </button>
                      </div>
                    )}
                    {feedback.kind === "network" && (
                      <button
                        type="button"
                        onClick={retryNetwork}
                        className="mt-3 rounded-full bg-rose-700 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-800"
                      >
                        {t("auth.feedback.retry")}
                      </button>
                    )}
                  </div>
                )}

                <button
                  type="submit"
                  className="w-full rounded-[18px] bg-[linear-gradient(180deg,#3466f6_0%,#2854e8_100%)] px-4 py-4 text-center text-white shadow-[0_12px_24px_rgba(40,84,232,0.18)] transition hover:brightness-[1.03] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] disabled:cursor-not-allowed disabled:opacity-70"
                  disabled={isSubmitting || isGoogleSubmitting}
                >
                  {isSubmitting
                    ? mode === "login"
                      ? t("auth.signingIn")
                      : t("auth.creatingAccount")
                    : mode === "login"
                      ? t("auth.logIn")
                      : t("auth.register")}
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
                          key={googleRetryVersion}
                          ref={attachGoogleButtonRef}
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
              <div className="flex items-center justify-center">
                <label htmlFor="login-language-select" className="sr-only">
                  {t("common.language")}
                </label>
                <div className="relative inline-flex items-center">
                  <Globe
                    className="pointer-events-none absolute left-3.5 h-4 w-4 text-slate-400"
                    aria-hidden="true"
                  />
                  <select
                    id="login-language-select"
                    value={lang}
                    onChange={(e) => setLang(e.target.value as Locale)}
                    aria-label={t("common.language")}
                    className="w-[156px] cursor-pointer appearance-none rounded-full border border-slate-300/80 bg-white py-2 pl-9.5 pr-8.5 text-[13px] font-medium text-slate-700 shadow-sm outline-none transition hover:border-slate-400 focus:border-[rgba(40,84,232,0.48)] focus:ring-2 focus:ring-[rgba(40,84,232,0.12)]"
                  >
                    {languageOptions.map((locale) => (
                      <option key={locale} value={locale}>
                        {languageLabels[locale]}
                      </option>
                    ))}
                  </select>
                  <ChevronDown
                    className="pointer-events-none absolute right-3 h-4 w-4 text-slate-400"
                    aria-hidden="true"
                  />
                </div>
              </div>
            </footer>
          </div>
        </section>
      </div>
    </main>
  );
}
