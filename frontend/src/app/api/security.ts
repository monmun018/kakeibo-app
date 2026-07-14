export type MutationSecurityOptions = {
  allowedOrigin: string;
  requireJson?: boolean;
  allowedContentTypes?: readonly string[];
};

function errorResponse(status: number, code: string): Response {
  return Response.json({ error: { code } }, { status });
}

export function assertSameOriginMutation(
  request: Request,
  options: MutationSecurityOptions,
): Response | null {
  const suppliedOrigin = request.headers.get("origin");
  let expected: string;
  let supplied: string;
  try {
    expected = new URL(options.allowedOrigin).origin;
    supplied = suppliedOrigin ? new URL(suppliedOrigin).origin : "";
  } catch {
    return errorResponse(403, "INVALID_ORIGIN");
  }
  if (!supplied || supplied !== expected) return errorResponse(403, "INVALID_ORIGIN");

  if (options.requireJson !== false) {
    const contentType = request.headers.get("content-type")?.split(";", 1)[0].trim();
    const allowedContentTypes = options.allowedContentTypes ?? ["application/json"];
    if (!contentType || !allowedContentTypes.includes(contentType)) {
      return errorResponse(415, "UNSUPPORTED_MEDIA_TYPE");
    }
  }
  return null;
}
