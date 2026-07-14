import { randomBytes } from "node:crypto";

export const SESSION_COOKIE_NAME = "__Host-kakeibo_session";
export const DEVELOPMENT_SESSION_COOKIE_NAME = "kakeibo_session";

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

export function isValidSessionId(value: string | null | undefined): value is string {
  return typeof value === "string" && SESSION_ID_PATTERN.test(value);
}

export function sessionCookieOptions(
  environment: "development" | "production" | "test" =
    process.env.NODE_ENV ?? "development",
): SessionCookieOptions {
  return {
    httpOnly: true,
    secure: environment === "production",
    sameSite: "lax",
    path: "/",
  };
}

export function sessionCookieName(
  environment: "development" | "production" | "test" =
    process.env.NODE_ENV ?? "development",
): string {
  return environment === "production" ? SESSION_COOKIE_NAME : DEVELOPMENT_SESSION_COOKIE_NAME;
}

export function readSessionId(
  request: Request,
  environment: "development" | "production" | "test" =
    process.env.NODE_ENV ?? "development",
): string | null {
  const name = sessionCookieName(environment);
  const cookieHeader = request.headers.get("cookie");
  if (!cookieHeader) return null;

  for (const item of cookieHeader.split(";")) {
    const separator = item.indexOf("=");
    if (separator < 0 || item.slice(0, separator).trim() !== name) continue;
    const value = item.slice(separator + 1).trim();
    return isValidSessionId(value) ? value : null;
  }
  return null;
}
