import { bffRequest } from "../../lib/bff-request";
import type { Budget, SetBudgetInput } from "./model";

export async function listBudgets(monthDate: string): Promise<Budget[]> {
  const query = new URLSearchParams({ month: monthDate });
  const dtos = await bffRequest<Budget[]>(`/budgets?${query.toString()}`);
  return dtos;
}

export async function saveBudget(input: SetBudgetInput): Promise<void> {
  await bffRequest<void>("/budgets", {
    method: "POST",
    json: input,
  });
}
