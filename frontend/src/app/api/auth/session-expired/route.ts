import { NextResponse } from "next/server";

import {
  configuredAppOrigin,
  expireSessionCookie,
  privateJson,
  withPrivateNoStore,
} from "../shared";

export function GET(_request: Request): NextResponse {
  const origin = configuredAppOrigin();
  const response = origin
    ? NextResponse.redirect(`${origin}/`)
    : privateJson({ authenticated: false }, 503);
  expireSessionCookie(response);
  return withPrivateNoStore(response);
}
