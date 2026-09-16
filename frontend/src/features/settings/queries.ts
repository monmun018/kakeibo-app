import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { getProfile, updateBaseCurrency, updatePassword, updateProfile } from "./api";
import type { UpdateBaseCurrencyInput, UpdatePasswordInput, UpdateProfileInput } from "./model";
import { analyticsKeys } from "../analytics/queries";
import { profileKeys } from "../profile/queries";

/**
 * Query key factory for user settings queries.
 */
export const settingsKeys = {
  all: ["settings"] as const,
  user: () => [...settingsKeys.all, "user"] as const,
};

const DEFAULT_STALE_TIME_MS = 60 * 1000; // 1 minute

/**
 * Hook to fetch current user settings/profile data.
 */
export function useUserSettings() {
  return useQuery({
    queryKey: settingsKeys.user(),
    queryFn: getProfile,
    staleTime: DEFAULT_STALE_TIME_MS,
  });
}

/**
 * Mutation hook to update user settings (e.g. preferred base currency).
 * Invalidates settings, profile, and analytics caches.
 */
export function useUpdateSettingsMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: UpdateBaseCurrencyInput) => updateBaseCurrency(input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: settingsKeys.all });
      queryClient.invalidateQueries({ queryKey: profileKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}

/**
 * Mutation hook to update user profile information from settings.
 */
export function useUpdateProfileMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: UpdateProfileInput) => updateProfile(input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: settingsKeys.all });
      queryClient.invalidateQueries({ queryKey: profileKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}

/**
 * Mutation hook to update or change user password from settings.
 */
export function useUpdatePasswordMutation() {
  return useMutation({
    mutationFn: (input: UpdatePasswordInput) => updatePassword(input),
  });
}
