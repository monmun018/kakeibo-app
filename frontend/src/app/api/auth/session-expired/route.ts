import { NextResponse } from "next/server";

import { expireSessionCookie } from "../shared";

export function GET(request: Request): NextResponse {
  const response = NextResponse.redirect(new URL("/", request.url));
  expireSessionCookie(response);
  return response;
}
