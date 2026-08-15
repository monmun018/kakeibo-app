import { parseApiError, type ParsedApiError } from "./api-error";
import { bffFetch } from "./bff-fetch";

export type BffResponseType = "json" | "text" | "blob";

export type BffRequestOptions = Omit<RequestInit, "body"> &
  (
    | { json?: unknown; body?: never }
    | { body: BodyInit; json?: never }
  ) & {
    responseType?: BffResponseType;
  };

type ErrorInput = {
  status?: number;
  code: string;
  serverMessage?: string;
  details?: Record<string, unknown>;
  fields?: ParsedApiError["fields"];
};

export class BffRequestError extends Error {
  readonly status?: number;
  readonly code: string;
  readonly serverMessage?: string;
  readonly details: Record<string, unknown>;
  readonly fields: ParsedApiError["fields"];

  constructor(input: ErrorInput) {
    super(input.code);
    this.name = "BffRequestError";
    this.status = input.status;
    this.code = input.code;
    this.serverMessage = input.serverMessage;
    this.details = input.details ?? {};
    this.fields = input.fields ?? {};
  }
}

function featurePath(path: string) {
  if (!path.startsWith("/") || path.startsWith("//")) {
    throw new TypeError("bffRequest requires a relative path beginning with /");
  }
  return `/api/bff${path}`;
}

function isAbortError(reason: unknown) {
  return (
    (reason instanceof Error && reason.name === "AbortError") ||
    (typeof reason === "object" && reason !== null && (reason as { name?: string }).name === "AbortError")
  );
}

function isBffUrlError(reason: unknown) {
  return reason instanceof TypeError && reason.message.includes("same-origin /api/ URLs");
}

async function errorPayload(response: Response): Promise<unknown> {
  const text = await response.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function responseError(response: Response, payload: unknown) {
  const parsed = parseApiError(payload);
  return new BffRequestError({
    status: response.status,
    code: parsed.code ?? "UNKNOWN",
    serverMessage: parsed.serverMessage || undefined,
    details: parsed.details,
    fields: parsed.fields,
  });
}

export async function bffRequest<T>(
  path: string,
  options?: BffRequestOptions,
): Promise<T> {
  const fullPath = featurePath(path);

  const { json, body, responseType = "json", headers: initHeaders, ...restOptions } = options ?? {};

  const headers = new Headers(initHeaders);
  let requestBody: BodyInit | null | undefined = body;

  if (json !== undefined) {
    requestBody = JSON.stringify(json);
    if (!headers.has("Content-Type")) {
      headers.set("Content-Type", "application/json");
    }
  } else if (
    requestBody === undefined &&
    !headers.has("Content-Type") &&
    ["POST", "PATCH", "PUT", "DELETE"].includes(restOptions.method?.toUpperCase() ?? "")
  ) {
    headers.set("Content-Type", "application/json");
  }

  let response: Response;
  try {
    response = await bffFetch(fullPath, {
      ...restOptions,
      headers,
      body: requestBody,
    });
  } catch (error) {
    if (isAbortError(error) || isBffUrlError(error)) {
      throw error;
    }
    throw new BffRequestError({
      code: "NETWORK_ERROR",
    });
  }

  if (!response.ok) {
    const payload = await errorPayload(response);
    throw responseError(response, payload);
  }

  if (response.status === 204 || response.status === 205) {
    return undefined as T;
  }

  if (responseType === "text") {
    const text = await response.text();
    return (text.length === 0 ? undefined : text) as T;
  }

  if (responseType === "blob") {
    return (await response.blob()) as T;
  }

  const text = await response.text();
  if (!text || text.trim() === "") {
    return undefined as T;
  }

  try {
    return JSON.parse(text) as T;
  } catch {
    throw new BffRequestError({
      status: response.status,
      code: "INVALID_RESPONSE",
    });
  }
}
