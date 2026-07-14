import { randomBytes } from "node:crypto";

export const SESSION_COOKIE_NAME = "__Host-kakeibo_session";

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
