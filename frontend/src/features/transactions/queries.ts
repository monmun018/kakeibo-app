import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createTransaction, deleteTransaction, listTransactions, updateTransaction } from "./api";
import type {
  TransactionListQuery,
  TransactionMutationInput,
  TransactionMutationResult,
  TransactionPage,
} from "./model";
import { accountsKeys } from "../accounts";
import { analyticsKeys } from "../analytics";
import { budgetsKeys } from "../budgets";
import { calendarKeys } from "../calendar";

export const transactionsKeys = {
  all: ["transactions"] as const,
  lists: () => [...transactionsKeys.all, "list"] as const,
  list: (filters?: TransactionListQuery) =>
    filters
      ? ([...transactionsKeys.all, "list", filters] as const)
      : ([...transactionsKeys.all, "list"] as const),
  details: () => [...transactionsKeys.all, "detail"] as const,
  detail: (id: string) => [...transactionsKeys.all, "detail", id] as const,
};

export function useTransactions(filters: TransactionListQuery) {
  return useQuery<TransactionPage>({
    queryKey: transactionsKeys.list(filters),
    queryFn: () => listTransactions(filters),
    staleTime: 60 * 1000,
  });
}

export function useCreateTransactionMutation() {
  const queryClient = useQueryClient();
  return useMutation<TransactionMutationResult, Error, TransactionMutationInput>({
    mutationFn: (data: TransactionMutationInput) => createTransaction(data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: transactionsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
      queryClient.invalidateQueries({ queryKey: accountsKeys.all });
      queryClient.invalidateQueries({ queryKey: budgetsKeys.all });
      queryClient.invalidateQueries({ queryKey: calendarKeys.all });
    },
  });
}

export function useUpdateTransactionMutation() {
  const queryClient = useQueryClient();
  return useMutation<
    TransactionMutationResult,
    Error,
    { transactionId: string; data: TransactionMutationInput }
  >({
    mutationFn: ({
      transactionId,
      data,
    }: {
      transactionId: string;
      data: TransactionMutationInput;
    }) => updateTransaction(transactionId, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: transactionsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
      queryClient.invalidateQueries({ queryKey: accountsKeys.all });
      queryClient.invalidateQueries({ queryKey: budgetsKeys.all });
      queryClient.invalidateQueries({ queryKey: calendarKeys.all });
    },
  });
}

export function useDeleteTransactionMutation() {
  const queryClient = useQueryClient();
  return useMutation<void, Error, { transactionId: string; commandKey: string }>({
    mutationFn: ({
      transactionId,
      commandKey,
    }: {
      transactionId: string;
      commandKey: string;
    }) => deleteTransaction(transactionId, commandKey),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: transactionsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
      queryClient.invalidateQueries({ queryKey: accountsKeys.all });
      queryClient.invalidateQueries({ queryKey: budgetsKeys.all });
      queryClient.invalidateQueries({ queryKey: calendarKeys.all });
    },
  });
}
