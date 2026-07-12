import "server-only";

import { NextResponse } from "next/server";

const JSON_CONTENT_TYPE = /^application\/json(?:\s*;\s*charset=[^;\s]+)?$/i;
const PRIVATE_NO_STORE = "private, no-store";

const securityError = (error: string, status: number) =>
  NextResponse.json({ error }, {
    status,
    headers: { "Cache-Control": PRIVATE_NO_STORE },
  });

export function assertSameOriginMutation(
  request: Request,
  allowedOrigin: string,
): NextResponse | null {
  const suppliedOrigin = request.headers.get("origin");
  let expected: string;
  let supplied: string;
  try {
    expected = new URL(allowedOrigin).origin;
    supplied = suppliedOrigin ? new URL(suppliedOrigin).origin : "";
  } catch {
    return securityError("forbidden", 403);
  }
  if (!suppliedOrigin || supplied !== expected || suppliedOrigin !== supplied) {
    return securityError("forbidden", 403);
  }
  if (!JSON_CONTENT_TYPE.test(request.headers.get("content-type") ?? "")) {
    return securityError("unsupported_media_type", 415);
  }
  return null;
}
