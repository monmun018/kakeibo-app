import { bffRequest } from "../../lib/bff-request";
import type { BaseCurrencyProfile, UpdateBaseCurrencyInput } from "./model";

export async function getBaseCurrencyProfile(): Promise<BaseCurrencyProfile> {
  return bffRequest<BaseCurrencyProfile>("/users/me");
}

export async function updateBaseCurrency(input: UpdateBaseCurrencyInput): Promise<BaseCurrencyProfile> {
  return bffRequest<BaseCurrencyProfile>("/users/me", {
    method: "PATCH",
    json: input,
  });
}
