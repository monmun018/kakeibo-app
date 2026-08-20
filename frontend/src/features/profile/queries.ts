import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { getProfile, updatePassword, updateProfile } from "./api";
import type { UpdatePasswordInput, UpdateProfileInput } from "./model";
import { analyticsKeys } from "../analytics/queries";

/**
 * Query key factory for user profile queries.
 */
export const profileKeys = {
  all: ["profile"] as const,
  me: () => [...profileKeys.all, "me"] as const,
};

const DEFAULT_STALE_TIME_MS = 60 * 1000; // 1 minute

/**
 * Hook to fetch the current user's profile information.
 */
export function useUserProfile() {
  return useQuery({
    queryKey: profileKeys.me(),
    queryFn: getProfile,
    staleTime: DEFAULT_STALE_TIME_MS,
  });
}

/**
 * Mutation hook to update the user profile (e.g. display name).
 * Invalidates profile and analytics query caches upon success.
 */
export function useUpdateProfileMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: UpdateProfileInput) => updateProfile(input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: profileKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}

/**
 * Mutation hook to update or set the user's password.
 */
export function useUpdatePasswordMutation() {
  return useMutation({
    mutationFn: (input: UpdatePasswordInput) => updatePassword(input),
  });
}
