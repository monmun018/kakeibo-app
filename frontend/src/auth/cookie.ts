import "server-only";

import { randomBytes } from "node:crypto";

/**
 * Checks if the configured origin is an IP address, localhost, or plain HTTP,
 * which cannot reliably support RFC 6265bis `__Host-` prefixed cookies in all browsers.
 */
export function isIpOrInsecureOrigin(origin?: string): boolean {
  if (!origin) return false;
  if (origin.startsWith("http://")) return true;
  try {
    const parsed = new URL(origin);
    const hostname = parsed.hostname;
    const ipv4Pattern = /^(?:\d{1,3}\.){3}\d{1,3}$/;
    const ipv6Pattern = /^[a-fA-F0-9:]+$/;
    if (
      hostname === "localhost" ||
      ipv4Pattern.test(hostname) ||
      (hostname.startsWith("[") && hostname.endsWith("]")) ||
      ipv6Pattern.test(hostname)
    ) {
      return true;
    }
  } catch {
    return false;
  }
  return false;
}

export const SESSION_COOKIE_NAME =
  process.env.SESSION_COOKIE_NAME ||
  (isIpOrInsecureOrigin(process.env.APP_ORIGIN) ? "kakeibo_session" : "__Host-kakeibo_session");

const SESSION_ID_PATTERN = /^[A-Za-z0-9_-]{43}$/;

export type SessionCookieOptions = {
  httpOnly: true;
  secure: boolean;
  sameSite: "lax";
  path: "/";
};

export function createSessionId(): string {
  return randomBytes(32).toString("base64url");
}

export function isValidSessionId(value: unknown): value is string {
  return typeof value === "string" && SESSION_ID_PATTERN.test(value);
}

export function sessionCookieOptions(
  environment: string = process.env.NODE_ENV,
  origin: string | undefined = process.env.APP_ORIGIN,
): SessionCookieOptions {
  const isHttpOnly = origin?.startsWith("http://") ?? false;
  return {
    httpOnly: true,
    secure: environment === "production" && !isHttpOnly,
    sameSite: "lax",
    path: "/",
  };
}
