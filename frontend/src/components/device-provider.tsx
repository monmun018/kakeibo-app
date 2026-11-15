"use client";

import {
  createContext,
  type ReactNode,
  useContext,
  useLayoutEffect,
  useSyncExternalStore,
} from "react";
import { DESKTOP_MEDIA_QUERY, type DeviceType } from "../lib/device";

type DeviceContextValue = {
  device: DeviceType;
  locked: boolean;
};

const DeviceContext = createContext<DeviceContextValue | null>(null);

const viewportListeners = new Set<() => void>();
let activeMediaQuery: MediaQueryList | null = null;

function notifyViewportListeners() {
  for (const listener of viewportListeners) {
    listener();
  }
}

function subscribeNoop() {
  return () => {};
}

function subscribeViewportDevice(onStoreChange: () => void) {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return () => {};
  }
  viewportListeners.add(onStoreChange);
  if (!activeMediaQuery) {
    activeMediaQuery = window.matchMedia(DESKTOP_MEDIA_QUERY);
    if (typeof activeMediaQuery.addEventListener === "function") {
      activeMediaQuery.addEventListener("change", notifyViewportListeners);
    } else {
      activeMediaQuery.addListener?.(notifyViewportListeners);
    }
  }
  return () => {
    viewportListeners.delete(onStoreChange);
    if (viewportListeners.size === 0 && activeMediaQuery) {
      if (typeof activeMediaQuery.removeEventListener === "function") {
        activeMediaQuery.removeEventListener("change", notifyViewportListeners);
      } else {
        activeMediaQuery.removeListener?.(notifyViewportListeners);
      }
      activeMediaQuery = null;
    }
  };
}

function getViewportDeviceSnapshot(): DeviceType {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return "desktop";
  }
  return window.matchMedia(DESKTOP_MEDIA_QUERY).matches ? "desktop" : "mobile";
}

function getViewportServerSnapshot(): DeviceType {
  return "desktop";
}

/**
 * Provides the SSR-determined initial device mode ("desktop" or "mobile") and tracks
 * live "(min-width: 1024px)" viewport changes after hydration unless explicitly locked.
 */
export function DeviceProvider({
  device,
  locked = true,
  children,
}: {
  device: DeviceType;
  locked?: boolean;
  children: ReactNode;
}) {
  const viewportDevice = useSyncExternalStore(
    locked ? subscribeNoop : subscribeViewportDevice,
    () =>
      typeof window === "undefined" || typeof window.matchMedia !== "function"
        ? device
        : getViewportDeviceSnapshot(),
    () => device,
  );
  const activeDevice = locked ? device : viewportDevice;

  useLayoutEffect(() => {
    if (locked || typeof document === "undefined") {
      return;
    }
    document.documentElement.dataset.device = activeDevice;
  }, [activeDevice, locked]);

  return (
    <DeviceContext.Provider value={{ device: activeDevice, locked }}>
      {children}
    </DeviceContext.Provider>
  );
}

/**
 * Returns the active device mode. Reads live viewport changes from DeviceProvider when unlocked,
 * preserves fixed modes when locked, and falls back to matchMedia when rendered standalone in tests.
 */
export function useDevice(): DeviceType {
  const ctx = useContext(DeviceContext);
  const fallbackDevice = useSyncExternalStore(
    ctx ? subscribeNoop : subscribeViewportDevice,
    getViewportDeviceSnapshot,
    getViewportServerSnapshot,
  );
  return ctx ? ctx.device : fallbackDevice;
}

export function useIsMobileDevice(): boolean {
  return useDevice() === "mobile";
}
