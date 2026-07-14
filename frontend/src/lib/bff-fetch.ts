"use client";

let redirectingToLogin = false;
const defaultRedirect = () => window.location.assign("/");
let redirectToLogin = defaultRedirect;

export async function bffFetch(path: string, init: RequestInit = {}): Promise<Response> {
  if (!path.startsWith("/") || path.startsWith("//")) {
    throw new TypeError("bffFetch path must be an absolute same-origin path");
  }

  const headers = new Headers(init.headers);
  headers.delete("Authorization");
  if (!headers.has("Accept-Language") && typeof document !== "undefined") {
    headers.set("Accept-Language", document.documentElement.lang || "en");
  }

  const response = await fetch(`/api/bff${path}`, {
    ...init,
    headers,
    credentials: "same-origin",
  });
  if (response.status === 401 && !redirectingToLogin && typeof window !== "undefined") {
    redirectingToLogin = true;
    redirectToLogin();
  }
  return response;
}

export function resetBffRedirectForTests() {
  redirectingToLogin = false;
  redirectToLogin = defaultRedirect;
}

export function setBffRedirectForTests(redirect: () => void) {
  redirectToLogin = redirect;
}
