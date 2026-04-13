export function isUiDemoMode() {
  if (process.env.NODE_ENV === "test" || process.env.VITEST === "true") {
    return false;
  }
  // Default ON to support UI-first iteration without backend.
  // Set NEXT_PUBLIC_UI_DEMO_MODE=0 to force live (API) mode.
  return (process.env.NEXT_PUBLIC_UI_DEMO_MODE ?? "1") !== "0";
}
