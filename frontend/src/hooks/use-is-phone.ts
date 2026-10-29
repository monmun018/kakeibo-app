"use client";

import { useSyncExternalStore } from "react";

function subscribe(onStoreChange: () => void) {
  if (typeof window === "undefined") {
    return () => {};
  }
  window.addEventListener("resize", onStoreChange);
  return () => window.removeEventListener("resize", onStoreChange);
}

function getSnapshot() {
  const ua = typeof navigator !== "undefined" ? navigator.userAgent.toLowerCase() : "";
  const uaPhone = /mobile|iphone|android|phone|ipod/.test(ua);
  const widthMatch =
    typeof window !== "undefined" && typeof window.matchMedia === "function"
      ? window.matchMedia("(max-width: 767px)").matches
      : false;
  return uaPhone || widthMatch;
}

function getServerSnapshot() {
  return false;
}

/**
 * Lightweight device check to gate mobile-only UI without relying solely on viewport CSS.
 * Detects common mobile user agents and also falls back to width for responsive testing.
 */
export function useIsPhone() {
  return useSyncExternalStore(subscribe, getSnapshot, getServerSnapshot);
}
