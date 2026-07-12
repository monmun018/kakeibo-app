import { navigateToSessionExpired } from "./bff-navigation";
import { apiRequestError, type Translate } from "./api-error";

let redirectStarted = false;
const REDIRECT_GUARD_TIMEOUT_MS = 1_500;
const UNSAFE_RAW_URL = /[\\\u0000-\u001f\u007f]/;
const ENCODED_UNSAFE_BYTE = /%(?:0[0-9a-f]|1[0-9a-f]|2f|5c|7f)/i;

function safeApiUrl(input: string) {
  if (typeof window === "undefined" || UNSAFE_RAW_URL.test(input) || ENCODED_UNSAFE_BYTE.test(input)) {
    throw new TypeError("bffFetch only accepts same-origin /api/ URLs");
  }
  let url: URL;
  try {
    url = new URL(input, window.location.origin);
  } catch {
    throw new TypeError("bffFetch only accepts same-origin /api/ URLs");
  }
  if (
    url.origin !== window.location.origin ||
    url.username !== "" ||
    url.password !== "" ||
    !url.pathname.startsWith("/api/")
  ) {
    throw new TypeError("bffFetch only accepts same-origin /api/ URLs");
  }
  return `${url.pathname}${url.search}${url.hash}`;
}

function beginLoginRedirect() {
  if (redirectStarted) return;
  redirectStarted = true;
  try {
    navigateToSessionExpired();
  } catch {
    redirectStarted = false;
    return;
  }
  window.setTimeout(() => {
    redirectStarted = false;
  }, REDIRECT_GUARD_TIMEOUT_MS);
}

export async function bffFetch(path: string, init: RequestInit = {}) {
  const url = safeApiUrl(path);
  const headers = new Headers(init.headers);
  if (!headers.has("Accept-Language") && typeof navigator !== "undefined" && navigator.language) {
    headers.set("Accept-Language", navigator.language);
  }

  const response = await fetch(url, {
    ...init,
    credentials: "same-origin",
    headers,
  });

  if (response.status === 401 && !redirectStarted && typeof window !== "undefined") {
    beginLoginRedirect();
  }

  return response;
}

export async function localizedBffFetch(t: Translate, path: string, init: RequestInit = {}) {
  try {
    return await bffFetch(path, init);
  } catch {
    throw apiRequestError({ error: { code: "NETWORK_ERROR" } }, t);
  }
}
