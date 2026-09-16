import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { listBudgets, saveBudget } from "./api";
import type { SetBudgetInput } from "./model";
import { analyticsKeys } from "../analytics/queries";

export const budgetsKeys = {
  all: ["budgets"] as const,
  byMonth: (month: string) => [...budgetsKeys.all, "month", month] as const,
};

function monthToDate(month: string) {
  return month ? `${month}-01` : "";
}

export function useBudgets(month: string) {
  return useQuery({
    queryKey: budgetsKeys.byMonth(month),
    queryFn: () => listBudgets(monthToDate(month)),
    staleTime: 60 * 1000,
  });
}

export function useSaveBudgetMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (input: SetBudgetInput) => saveBudget(input),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: budgetsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}
