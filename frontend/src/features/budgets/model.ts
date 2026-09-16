export type Budget = {
  id: string;
  categoryId: string;
  categoryName: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
};

export type SetBudgetInput = {
  categoryId: string;
  month: string;
  amount: number;
};
