import { apiRequestError, localizedFetch, type Translate } from "../../lib/api-error";
import { navigateToSessionExpired } from "../../lib/bff-navigation";
import { BffRequestError } from "../../lib/bff-request";

export type ReauthScope = { action: string; target: string };

export type EmailChallenge = { emailHint: string; resendAvailableAt: string };

export type ActionChallenge = ReauthScope & { method: "PASSWORD" | "EMAIL_OTP" };

export function readActionChallenge(error: unknown): ActionChallenge | null {
  if (!(error instanceof BffRequestError) || error.status !== 403 || error.code !== "REAUTH_REQUIRED") {
    return null;
  }
  const { action, target, allowedMethods } = error.details;
  if (typeof action !== "string" || typeof target !== "string" || !Array.isArray(allowedMethods)) {
    return null;
  }
  if (allowedMethods.includes("PASSWORD")) return { action, target, method: "PASSWORD" };
  if (allowedMethods.includes("EMAIL_OTP")) return { action, target, method: "EMAIL_OTP" };
  return null;
}

export function reauthHeaders(grantId?: string): HeadersInit | undefined {
  return grantId ? { "X-Reauth-Grant": grantId } : undefined;
}

async function postChallenge(t: Translate, path: string, body: object) {
  const response = await localizedFetch(t, `/api/auth/reauth/${path}`, {
    method: "POST",
    credentials: "same-origin",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (response.status === 401) navigateToSessionExpired();
  const payload: unknown = await response.json().catch(() => null);
  if (!response.ok) throw apiRequestError(payload, t);
  return payload;
}

export async function sendReauthCode(t: Translate, scope: ReauthScope): Promise<EmailChallenge> {
  const payload = await postChallenge(t, "email/send", scope) as Partial<EmailChallenge> | null;
  if (typeof payload?.emailHint !== "string" || typeof payload.resendAvailableAt !== "string") {
    throw apiRequestError(null, t);
  }
  return { emailHint: payload.emailHint, resendAvailableAt: payload.resendAvailableAt };
}

export async function verifyReauth(
  t: Translate,
  scope: ReauthScope,
  credentials: { currentPassword: string } | { code: string },
): Promise<string> {
  const path = "currentPassword" in credentials ? "verify-password" : "email/verify";
  const payload = await postChallenge(t, path, { ...scope, ...credentials }) as {
    verified?: boolean;
    grantId?: string;
  } | null;
  if (payload?.verified !== true || typeof payload.grantId !== "string" || !payload.grantId) {
    throw apiRequestError(null, t);
  }
  return payload.grantId;
}
