import { bffRequest } from "../../lib/bff-request";
import type { Profile, UpdatePasswordInput, UpdateProfileInput } from "./model";

export async function getProfile(): Promise<Profile> {
  return bffRequest<Profile>("/users/me");
}

export async function updateProfile(input: UpdateProfileInput): Promise<Profile> {
  return bffRequest<Profile>("/users/me", {
    method: "PATCH",
    json: input,
  });
}

export async function updatePassword(input: UpdatePasswordInput): Promise<void> {
  await bffRequest<void>("/users/me/password", {
    method: "POST",
    json: input,
  });
}
