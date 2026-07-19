export const SIDEBAR_PREFERENCE_KEY = "sidebar-collapsed";

export function parseSidebarPreference(value: string | undefined): boolean | undefined {
  if (value === "1") return true;
  if (value === "0") return false;
  return undefined;
}

export function sidebarPreferenceCookie(collapsed: boolean, secure: boolean): string {
  return `${SIDEBAR_PREFERENCE_KEY}=${collapsed ? "1" : "0"}; Path=/; Max-Age=31536000; SameSite=Lax${
    secure ? "; Secure" : ""
  }`;
}
