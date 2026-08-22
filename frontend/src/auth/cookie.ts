import "server-only";

import { randomBytes } from "node:crypto";

export const SESSION_COOKIE_NAME = process.env.SESSION_COOKIE_NAME || "kakeibo_session";
export const SESSION_COOKIE_NAMES = [
  ...new Set([SESSION_COOKIE_NAME, "kakeibo_session", "__Host-kakeibo_session"]),
];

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
