"use client";

import { createContext, type ReactNode, useContext, useSyncExternalStore } from "react";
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
 * Provides the SSR-determined device mode ("desktop" or "mobile") to protected and public trees
 * so PC and Mobile render cleanly separated shells and feature views without dynamic CSS switching.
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
  return <DeviceContext.Provider value={{ device, locked }}>{children}</DeviceContext.Provider>;
}

/**
 * Returns the active device mode. Uses the SSR-locked context when wrapped in DeviceProvider,
 * and falls back to matchMedia only when components render standalone in unit tests.
 */
export function useDevice(): DeviceType {
  const ctx = useContext(DeviceContext);
  const fallbackDevice = useSyncExternalStore(
    ctx?.locked ? subscribeNoop : subscribeViewportDevice,
    getViewportDeviceSnapshot,
    getViewportServerSnapshot,
  );
  if (ctx?.locked) {
    return ctx.device;
  }
  return ctx?.device ?? fallbackDevice;
}

export function useIsMobileDevice(): boolean {
  return useDevice() === "mobile";
}
