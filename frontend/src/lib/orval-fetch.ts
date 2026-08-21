import { bffRequest, type BffRequestOptions } from "./bff-request";

/**
 * Adapts Orval's fetch client to the same-origin BFF request contract.
 * Generated operations must not call the backend directly or bypass session handling.
 */
export async function orvalFetch<T>(path: string, options: RequestInit): Promise<T> {
  const { body, ...requestOptions } = options;
  const baseOptions: Omit<BffRequestOptions, "body" | "json"> = requestOptions;

  if (body === undefined || body === null) {
    return bffRequest<T>(path, baseOptions);
  }

  return bffRequest<T>(path, {
    ...baseOptions,
    body,
  });
}
