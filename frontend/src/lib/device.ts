export type DeviceType = "desktop" | "mobile";

export const DEVICE_OVERRIDE_COOKIE = "kakeibo-device";
export const DESKTOP_MEDIA_QUERY = "(min-width: 1024px)";

const MOBILE_USER_AGENT_PATTERN =
  /android|webos|iphone|ipod|blackberry|iemobile|opera mini|mobile|phone/i;

export function parseDeviceOverride(value?: string | null): DeviceType | undefined {
  if (value === "desktop" || value === "mobile") {
    return value;
  }
  return undefined;
}

/**
 * Resolves the target UI device on the server so SSR emits only PC or Mobile shell markup and styles.
 * Priority: explicit test/QA cookie override -> Sec-CH-UA-Mobile hint -> User-Agent -> desktop default.
 */
export function resolveDeviceFromHeaders({
  userAgent,
  secChUaMobile,
  overrideCookie,
}: {
  userAgent?: string | null;
  secChUaMobile?: string | null;
  overrideCookie?: string | null;
}): DeviceType {
  const override = parseDeviceOverride(overrideCookie);
  if (override) {
    return override;
  }

  const mobileHint = secChUaMobile?.trim();
  if (mobileHint === "?1") {
    return "mobile";
  }
  if (mobileHint === "?0") {
    return "desktop";
  }

  if (userAgent && MOBILE_USER_AGENT_PATTERN.test(userAgent)) {
    return "mobile";
  }

  return "desktop";
}
