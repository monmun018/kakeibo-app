import type { NextResponse } from "next/server";
import { handleReauthProofExchange } from "../shared";

export async function POST(request: Request): Promise<NextResponse> {
  return handleReauthProofExchange(request, "/reauth/verify-password");
}
