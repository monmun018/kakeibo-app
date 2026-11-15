import "server-only";
import * as nextHeaders from "next/headers";
import {
  DEVICE_OVERRIDE_COOKIE,
  parseDeviceOverride,
  resolveDeviceFromHeaders,
  type DeviceType,
} from "./device";

export type ServerDeviceState = {
  device: DeviceType;
  hasExplicitOverride: boolean;
};

/**
 * Reads incoming Next.js request headers and cookies to determine whether the request targets
 * the PC or Mobile layout during SSR and whether an explicit override cookie locks that choice.
 */
export async function resolveServerDeviceState(): Promise<ServerDeviceState> {
  let overrideCookie: string | undefined;
  let userAgent: string | null = null;
  let secChUaMobile: string | null = null;

  try {
    if (typeof nextHeaders.cookies === "function") {
      const cookieStore = await nextHeaders.cookies();
      overrideCookie = cookieStore.get(DEVICE_OVERRIDE_COOKIE)?.value;
    }
  } catch {
    // Ignore cookie access errors outside an active request scope.
  }

  try {
    if (typeof nextHeaders.headers === "function") {
      const headerStore = await nextHeaders.headers();
      userAgent = headerStore.get("user-agent");
      secChUaMobile = headerStore.get("sec-ch-ua-mobile");
    }
  } catch {
    // Ignore header access errors outside an active request scope.
  }

  return {
    device: resolveDeviceFromHeaders({
      userAgent,
      secChUaMobile,
      overrideCookie,
    }),
    hasExplicitOverride: Boolean(parseDeviceOverride(overrideCookie)),
  };
}

/**
 * Reads incoming Next.js request headers and cookies to determine whether the request targets
 * the PC or Mobile layout during SSR. Falls back to "desktop" when header APIs are absent in tests.
 */
export async function resolveServerDevice(): Promise<DeviceType> {
  return (await resolveServerDeviceState()).device;
}
