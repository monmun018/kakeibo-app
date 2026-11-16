import "server-only";

import { randomBytes } from "node:crypto";
import { requireHttpsAuthOrigin } from "./https-origin.mjs";

export const SESSION_COOKIE_NAME = process.env.SESSION_COOKIE_NAME || "kakeibo_session";

const SESSION_ID_PATTERN = /^[A-Za-z0-9_-]{43}$/;

export type SessionCookieOptions = {
  httpOnly: true;
  secure: boolean;
  sameSite: "lax";
  path: "/";
  maxAge?: number;
};

export function createSessionId(): string {
  return randomBytes(32).toString("base64url");
}

export function isValidSessionId(value: unknown): value is string {
  return typeof value === "string" && SESSION_ID_PATTERN.test(value);
}

export function remainingCookieMaxAgeSeconds(
  absoluteExpiresAt: number,
  now: number = Date.now(),
): number {
  return Math.max(0, Math.floor((absoluteExpiresAt - now) / 1_000));
}

export function sessionCookieOptions(
  environment: string = process.env.NODE_ENV,
  origin: string | undefined = process.env.APP_ORIGIN,
  persistentOptions?: { maxAgeSeconds?: number },
): SessionCookieOptions {
  requireHttpsAuthOrigin({ ...process.env, APP_ORIGIN: origin });
  const localHttp = origin?.startsWith("http://") ?? false;
  const base: SessionCookieOptions = {
    httpOnly: true,
    secure: environment === "production" && !localHttp,
    sameSite: "lax",
    path: "/",
  };
  if (persistentOptions?.maxAgeSeconds !== undefined) {
    base.maxAge = Math.max(0, Math.floor(persistentOptions.maxAgeSeconds));
  }
  return base;
}
