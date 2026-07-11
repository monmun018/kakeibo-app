"use client";

type AuthResponse = { accessToken?: string; tokenType?: string };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = DEFAULT_API_BASE_URL.trim().replace(/\/+$/, "");

let accessToken = "";

export type RefreshAuthResult = "authenticated" | "unauthenticated" | "unavailable";

export function getAccessToken() {
  return accessToken;
}

export function setAccessToken(token: string) {
  accessToken = token;
  clearLegacyTokenStorage();
}

export function persistAuth(auth: AuthResponse) {
  setAccessToken(auth.accessToken || "");
}

export function clearAuth() {
  accessToken = "";
  clearLegacyTokenStorage();
}

export function clearLegacyTokenStorage() {
  if (typeof window === "undefined") return;
  localStorage.removeItem("accessToken");
  localStorage.removeItem("refreshToken");
}

export async function refreshAuth(): Promise<RefreshAuthResult> {
  try {
    const response = await fetch(`${API_BASE_URL}/auth/refresh`, {
      method: "POST",
      credentials: "include",
    });
    if (response.status === 401 || response.status === 403) {
      clearAuth();
      return "unauthenticated";
    }
    if (!response.ok) return "unavailable";
    const payload = (await response.json()) as AuthResponse;
    persistAuth(payload);
    return accessToken ? "authenticated" : "unauthenticated";
  } catch {
    return "unavailable";
  }
}

export async function logoutAuth() {
  clearAuth();
  try {
    await fetch(`${API_BASE_URL}/auth/logout`, {
      method: "POST",
      credentials: "include",
    });
  } catch {
    // Local logout should still complete if the backend is temporarily unavailable.
  }
}

export function authHeaders(headers?: HeadersInit) {
  const next = new Headers(headers || {});
  if (accessToken) next.set("Authorization", `Bearer ${accessToken}`);
  return next;
}

export function authFetch(input: RequestInfo | URL, init?: RequestInit) {
  return fetch(input, {
    ...init,
    credentials: init?.credentials ?? "include",
    headers: authHeaders(init?.headers),
  });
}
