import { describe, expect, it } from "vitest";
import { presentAuthError } from "../lib/auth-error";

const messages: Record<string, string> = {
  "auth.errors.emailAlreadyRegistered.title": "This email is already in use",
  "auth.errors.emailAlreadyRegistered.description": "This email is linked to an account.",
  "auth.errors.invalidCredentials.title": "Unable to log in",
  "auth.errors.invalidCredentials.description": "The email or password is incorrect.",
  "auth.errors.rateLimited.title": "Too many attempts",
  "auth.errors.rateLimited.description": "Wait {minutes} minutes before trying again.",
  "auth.errors.googleFailed.title": "Google sign-in failed",
  "auth.errors.googleFailed.description": "Try Google again or use email and password.",
  "auth.actions.logIn": "Log in",
  "auth.actions.useAnotherEmail": "Use another email",
  "auth.actions.retry": "Retry",
  "apiErrors.codes.NETWORK_ERROR.title": "Cannot connect",
  "apiErrors.codes.NETWORK_ERROR.description": "Check your connection and try again.",
  "apiErrors.fallback.title": "Unable to complete the request",
  "apiErrors.fallback.description": "Please try again later.",
};
const t = (key: string, params?: Record<string, string | number>) => {
  const value = messages[key] ?? key;
  return Object.entries(params ?? {}).reduce((text, [name, replacement]) =>
    text.replace(`{${name}}`, String(replacement)), value);
};

describe("auth error presentation", () => {
  it("offers working recovery actions for duplicate registration", () => {
    const feedback = presentAuthError({ error: { code: "AUTH_EMAIL_ALREADY_REGISTERED" } }, t, "register");

    expect(feedback.title).toBe("This email is already in use");
    expect(feedback.actions).toEqual(["switch-to-login", "edit-registration-email"]);
  });

  it("keeps invalid credentials deliberately ambiguous", () => {
    const feedback = presentAuthError({ error: { code: "AUTH_INVALID_CREDENTIALS" } }, t, "login");

    expect(feedback.description).toBe("The email or password is incorrect.");
    expect(feedback.description).not.toMatch(/email exists|password is wrong/i);
  });

  it("rounds the recovery wait up and falls back safely", () => {
    const supplied = presentAuthError({
      error: { code: "AUTH_RATE_LIMITED", details: { retryAfterSeconds: 125 } },
    }, t, "login");
    const fallback = presentAuthError({ error: { code: "AUTH_RATE_LIMITED" } }, t, "login");

    expect(supplied.description).toContain("3 minutes");
    expect(fallback.description).toContain("10 minutes");
  });

  it("makes a network failure explicitly retryable", () => {
    const feedback = presentAuthError({ error: { code: "NETWORK_ERROR" } }, t, "login");
    expect(feedback.actions).toEqual(["retry"]);
  });
});
