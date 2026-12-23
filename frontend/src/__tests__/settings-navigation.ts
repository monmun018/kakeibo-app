import { useSyncExternalStore } from "react";
import { vi } from "vitest";

// Emulate the App Router publishing native history replacements to useSearchParams.
function subscribe(notify: () => void) {
  const replace = window.history.replaceState.bind(window.history);
  const spy = vi.spyOn(window.history, "replaceState").mockImplementation((...args) => {
    replace(...args);
    notify();
  });
  return () => spy.mockRestore();
}

export function useTestSearchParams() {
  return new URLSearchParams(useSyncExternalStore(subscribe, () => window.location.search));
}
