"use client";

import { useSyncExternalStore } from "react";

const ACTIVITY_REQUEST_INTERVAL_MS = 60_000;
const emptySnapshot = () => null;

function subscribeToActivity() {
  let lastRequestAt = -Infinity;

  function recordActivity() {
    if (document.visibilityState !== "visible") return;
    const now = Date.now();
    if (now - lastRequestAt < ACTIVITY_REQUEST_INTERVAL_MS) return;
    lastRequestAt = now;
    void fetch("/api/auth/session", {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: "{}",
    }).catch(() => undefined);
  }

  function handleActivity(event: Event) {
    if (event.isTrusted) recordActivity();
  }

  recordActivity();
  document.addEventListener("visibilitychange", handleActivity);
  window.addEventListener("pointerdown", handleActivity);
  window.addEventListener("keydown", handleActivity);
  return () => {
    document.removeEventListener("visibilitychange", handleActivity);
    window.removeEventListener("pointerdown", handleActivity);
    window.removeEventListener("keydown", handleActivity);
  };
}

export function SessionActivity() {
  useSyncExternalStore(subscribeToActivity, emptySnapshot, emptySnapshot);
  return null;
}
