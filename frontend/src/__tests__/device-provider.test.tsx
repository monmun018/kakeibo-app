import React from "react";
import { act, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { DeviceProvider, useDevice } from "../components/device-provider";

function createMatchMediaController(initialMatches: boolean) {
  let matches = initialMatches;
  const listeners = new Set<(event: MediaQueryListEvent) => void>();

  const mediaQueryList = {
    media: "(min-width: 1024px)",
    get matches() {
      return matches;
    },
    onchange: null,
    addEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) => {
      listeners.add(listener);
    },
    removeEventListener: (_type: string, listener: (event: MediaQueryListEvent) => void) => {
      listeners.delete(listener);
    },
    addListener: (listener: (event: MediaQueryListEvent) => void) => {
      listeners.add(listener);
    },
    removeListener: (listener: (event: MediaQueryListEvent) => void) => {
      listeners.delete(listener);
    },
    dispatchEvent: () => true,
  } as unknown as MediaQueryList;

  return {
    matchMedia: () => mediaQueryList,
    setMatches(next: boolean) {
      matches = next;
      const event = { matches: next, media: "(min-width: 1024px)" } as MediaQueryListEvent;
      for (const listener of listeners) {
        listener(event);
      }
    },
  };
}

function DeviceProbe() {
  return <span data-testid="device-probe">{useDevice()}</span>;
}

describe("DeviceProvider", () => {
  const originalMatchMedia = window.matchMedia;

  afterEach(() => {
    Object.defineProperty(window, "matchMedia", {
      value: originalMatchMedia,
      configurable: true,
      writable: true,
    });
    delete document.documentElement.dataset.device;
  });

  it("updates useDevice and html data-device across viewport changes when unlocked", () => {
    const controller = createMatchMediaController(true);
    Object.defineProperty(window, "matchMedia", {
      value: controller.matchMedia,
      configurable: true,
      writable: true,
    });

    render(
      <DeviceProvider device="desktop" locked={false}>
        <DeviceProbe />
      </DeviceProvider>,
    );

    expect(screen.getByTestId("device-probe")).toHaveTextContent("desktop");
    expect(document.documentElement.dataset.device).toBe("desktop");

    act(() => {
      controller.setMatches(false);
    });
    expect(screen.getByTestId("device-probe")).toHaveTextContent("mobile");
    expect(document.documentElement.dataset.device).toBe("mobile");

    act(() => {
      controller.setMatches(true);
    });
    expect(screen.getByTestId("device-probe")).toHaveTextContent("desktop");
    expect(document.documentElement.dataset.device).toBe("desktop");
  });

  it("preserves the SSR-selected device across viewport changes when locked", () => {
    const controller = createMatchMediaController(true);
    Object.defineProperty(window, "matchMedia", {
      value: controller.matchMedia,
      configurable: true,
      writable: true,
    });

    render(
      <DeviceProvider device="mobile" locked>
        <DeviceProbe />
      </DeviceProvider>,
    );

    expect(screen.getByTestId("device-probe")).toHaveTextContent("mobile");

    act(() => {
      controller.setMatches(false);
      controller.setMatches(true);
    });
    expect(screen.getByTestId("device-probe")).toHaveTextContent("mobile");
  });
});
