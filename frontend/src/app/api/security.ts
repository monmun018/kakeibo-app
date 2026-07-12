import "server-only";

import { NextResponse } from "next/server";

const JSON_CONTENT_TYPE = /^application\/json(?:\s*;\s*charset=[^;\s]+)?$/i;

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
    return NextResponse.json({ error: "forbidden" }, { status: 403 });
  }
  if (!suppliedOrigin || supplied !== expected || suppliedOrigin !== supplied) {
    return NextResponse.json({ error: "forbidden" }, { status: 403 });
  }
  if (!JSON_CONTENT_TYPE.test(request.headers.get("content-type") ?? "")) {
    return NextResponse.json({ error: "unsupported_media_type" }, { status: 415 });
  }
  return null;
}
