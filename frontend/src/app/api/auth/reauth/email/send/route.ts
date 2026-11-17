import type { NextResponse } from "next/server";
import { handleReauthEmailSend } from "../../shared";

export async function POST(request: Request): Promise<NextResponse> {
  return handleReauthEmailSend(request);
}
