export type ApiErrorPayload = {
  error?: {
    code?: string;
    message?: string;
    serverMessage?: string;
    details?: { fields?: Record<string, unknown>; [key: string]: unknown };
    fields?: Record<string, unknown>;
  };
  code?: string;
  message?: string;
  serverMessage?: string;
  details?: { fields?: Record<string, unknown>; [key: string]: unknown };
  fields?: Record<string, unknown>;
};

export type Translate = (key: string, params?: Record<string, string | number>) => string;

export type ParsedApiError = {
  code?: string;
  serverMessage?: string;
  details: Record<string, unknown>;
  fields: Record<string, { messageKey: string; params?: Record<string, string | number> }>;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function parseApiError(payload: unknown): ParsedApiError {
  if (!isRecord(payload)) {
    return { code: "UNKNOWN", details: {}, fields: {} };
  }

  const body = (isRecord(payload.error) ? payload.error : payload) as ApiErrorPayload["error"];
  const code = typeof body?.code === "string" ? body.code : undefined;
  const serverMessage =
    typeof body?.serverMessage === "string"
      ? body.serverMessage.trim()
      : typeof body?.message === "string"
        ? body.message.trim()
        : "";
  const details = isRecord(body?.details) ? body.details : {};
  const rawFields = isRecord(details.fields) ? details.fields : isRecord(body?.fields) ? body.fields : {};
  const fields = Object.fromEntries(
    Object.entries(rawFields).map(([field, violation]) => {
      if (!isRecord(violation) || typeof violation.messageKey !== "string") {
        return [field, { messageKey: "apiErrors.validation.invalid" }];
      }
      const params = isRecord(violation.params)
        ? Object.fromEntries(
            Object.entries(violation.params).filter(
              ([, value]) => typeof value === "string" || typeof value === "number",
            ),
          )
        : undefined;
      return [field, { messageKey: violation.messageKey, params }];
    }),
  );

  return { code, serverMessage, details, fields };
}

function translatedOrFallback(
  t: Translate,
  key: string,
  fallbackKey: string,
  params?: Record<string, string | number>,
) {
  const value = t(key, params);
  return value === key ? t(fallbackKey, params) : value;
}

export function presentApiError(payload: unknown, t: Translate) {
  const parsed = parseApiError(payload);
  const code = parsed.code ?? "UNKNOWN";
  const fieldSummary = Object.entries(parsed.fields)
    .map(([field, violation]) => {
      const label = translatedOrFallback(t, `apiErrors.fields.${field}`, "apiErrors.fields.unknown");
      const message = translatedOrFallback(
        t,
        violation.messageKey,
        "apiErrors.validation.invalid",
        violation.params,
      );
      return `${label}: ${message}`;
    })
    .join("; ");

  return {
    ...parsed,
    title: translatedOrFallback(t, `apiErrors.codes.${code}.title`, "apiErrors.fallback.title"),
    description:
      fieldSummary ||
      translatedOrFallback(t, `apiErrors.codes.${code}.description`, "apiErrors.fallback.description"),
  };
}

export class ApiRequestError extends Error {
  readonly code?: string;
  readonly details: ParsedApiError["details"];
  readonly fields: ParsedApiError["fields"];
  readonly title: string;
  readonly description: string;

  constructor(error: ReturnType<typeof presentApiError>) {
    super(`${error.title}. ${error.description}`);
    this.name = "ApiRequestError";
    this.title = error.title;
    this.description = error.description;
    this.code = error.code;
    this.details = error.details;
    this.fields = error.fields;
  }
}

export function apiRequestError(payload: unknown, t: Translate) {
  return new ApiRequestError(presentApiError(payload, t));
}

export function extractErrorMessage(payload: unknown, t: Translate) {
  const error = presentApiError(payload, t);
  return `${error.title}. ${error.description}`;
}

export async function localizedFetch(t: Translate, input: RequestInfo | URL, init?: RequestInit) {
  try {
    return await fetch(input, init);
  } catch {
    throw apiRequestError({ error: { code: "NETWORK_ERROR" } }, t);
  }
}
