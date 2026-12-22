import { bffRequest } from "../../lib/bff-request";
import { reauthHeaders } from "../reauth";
import type {
  BaseCurrencyProfile,
  BrowserSession,
  Profile,
  UpdateBaseCurrencyInput,
  UpdatePasswordInput,
  UpdateProfileInput,
} from "./model";

export async function getProfile(): Promise<Profile> {
  return bffRequest<Profile>("/users/me");
}

export async function updateProfile(input: UpdateProfileInput): Promise<Profile> {
  return bffRequest<Profile>("/users/me", {
    method: "PATCH",
    json: input,
  });
}

export async function updatePassword(input: UpdatePasswordInput, grantId?: string): Promise<void> {
  await bffRequest<void>("/users/me/password", {
    method: "POST",
    headers: reauthHeaders(grantId),
    json: input,
  });
}

export async function getBaseCurrencyProfile(): Promise<BaseCurrencyProfile> {
  return bffRequest<BaseCurrencyProfile>("/users/me");
}

export async function updateBaseCurrency(input: UpdateBaseCurrencyInput): Promise<BaseCurrencyProfile> {
  return bffRequest<BaseCurrencyProfile>("/users/me", {
    method: "PATCH",
    json: input,
  });
}

const sessionsPath = "/users/me/sessions";

export async function listBrowserSessions(signal?: AbortSignal): Promise<BrowserSession[]> {
  const result = await bffRequest<{ sessions: BrowserSession[] }>(sessionsPath, { signal });
  return result?.sessions ?? [];
}

export function revokeBrowserSession(deviceId: string, grantId?: string) {
  return bffRequest<{ revokedCurrentSession: boolean }>(
    `${sessionsPath}/${encodeURIComponent(deviceId)}/revoke`,
    {
      method: "POST",
      headers: reauthHeaders(grantId),
    },
  );
}

export function revokeAllBrowserSessions(grantId?: string) {
  return bffRequest(`${sessionsPath}/revoke-all`, {
    method: "POST",
    headers: reauthHeaders(grantId),
  });
}
