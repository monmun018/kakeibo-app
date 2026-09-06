import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  archiveAccount,
  createAccount,
  deleteAccount,
  getAccountDeletionPreview,
  listAccounts,
  unarchiveAccount,
  updateAccount,
} from "./api";
import type { Account, AccountUpsertInput, DeleteAccountInput } from "./model";
import { budgetsKeys } from "../budgets/queries";
import { analyticsKeys } from "../analytics/queries";

export const accountsKeys = {
  all: ["accounts"] as const,
  list: (status?: "active" | "archived" | "all") => [...accountsKeys.all, "list", status ?? "all"] as const,
  preview: (id: string) => [...accountsKeys.all, "preview", id] as const,
};

export function useAccounts(status?: "active" | "archived" | "all") {
  return useQuery({
    queryKey: accountsKeys.list(status),
    queryFn: () => listAccounts(status),
    staleTime: 60 * 1000,
  });
}

export function useAccountDeletionPreview(id: string, enabled = true) {
  return useQuery({
    queryKey: accountsKeys.preview(id),
    queryFn: () => getAccountDeletionPreview(id),
    enabled: Boolean(id) && enabled,
    staleTime: 0,
  });
}

function invalidateAccountRelatedQueries(queryClient: ReturnType<typeof useQueryClient>) {
  queryClient.invalidateQueries({ queryKey: accountsKeys.all });
  queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
  queryClient.invalidateQueries({ queryKey: ["transactions"] });
  queryClient.invalidateQueries({ queryKey: ["calendar"] });
  queryClient.invalidateQueries({ queryKey: budgetsKeys.all });
  queryClient.invalidateQueries({ queryKey: ["dashboard"] });
}

export function useCreateAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: Parameters<typeof createAccount>[0]) => createAccount(data),
    onSuccess: () => invalidateAccountRelatedQueries(queryClient),
  });
}

export function useUpdateAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: Parameters<typeof updateAccount>[1] }) =>
      updateAccount(id, data),
    onSuccess: () => invalidateAccountRelatedQueries(queryClient),
  });
}

export function useArchiveAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => archiveAccount(id),
    onSuccess: () => invalidateAccountRelatedQueries(queryClient),
  });
}

export function useUnarchiveAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => unarchiveAccount(id),
    onSuccess: () => invalidateAccountRelatedQueries(queryClient),
  });
}

export function useDeleteAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload?: DeleteAccountInput }) =>
      deleteAccount(id, payload),
    onSuccess: () => invalidateAccountRelatedQueries(queryClient),
  });
}
