import { bffRequest, type BffRequestOptions } from "./bff-request";

const BLOB_RESPONSE_PATHS = [
  /^\/export\/jobs\/[^/]+\/download$/,
  /^\/import\/csv\/sessions\/[^/]+\/error-report$/,
  /^\/receipts\/[^/]+\/preview\/content$/,
];

function isBlobResponsePath(path: string): boolean {
  return BLOB_RESPONSE_PATHS.some((pattern) => pattern.test(path.split("?")[0]));
}

/**
 * Adapts Orval's fetch client to the same-origin BFF request contract.
 * Generated operations must not call the backend directly or bypass session handling.
 */
export async function orvalFetch<T>(path: string, options: RequestInit): Promise<T> {
  const { body, ...requestOptions } = options;
  const baseOptions: Omit<BffRequestOptions, "body" | "json"> = {
    ...requestOptions,
    ...(isBlobResponsePath(path) ? { responseType: "blob" as const } : {}),
  };

  if (body === undefined || body === null) {
    return bffRequest<T>(path, baseOptions);
  }

  return bffRequest<T>(path, {
    ...baseOptions,
    body,
  });
}
