export type TopCategory = {
  categoryId: string;
  categoryName: string;
  color?: string | null;
  transactionCount: number;
  amount: number;
};

export type CalendarDayAggregate = {
  date: string;
  incomeTotal: number;
  expenseTotal: number;
  net: number;
  transferCount: number;
  incomeCount: number;
  expenseCount: number;
  transactionCount: number;
  topCategories?: TopCategory[];
};

export type CalendarMonthResponse = {
  month: string;
  days: CalendarDayAggregate[];
};

export type CalendarDayItem = {
  id: string;
  type: "income" | "expense" | "transfer";
  accountId: string;
  accountName: string;
  toAccountId?: string;
  toAccountName?: string;
  categoryId?: string;
  categoryName?: string;
  amount: number;
  currency: string;
  txnDate: string;
  note?: string;
  postingStatus?: string;
  originKind?: string;
  originAccountName?: string;
  originTransferDirection?: string;
};

export type CalendarDayResponse = {
  date: string;
  incomeTotal: number;
  expenseTotal: number;
  net: number;
  transferCount: number;
  items: CalendarDayItem[];
};

export type CalendarMonthQuery = {
  month: string;
  accountId?: string;
  type?: string;
  categoryId?: string;
};

export type CalendarDayQuery = {
  date: string;
  accountId?: string;
  type?: string;
  categoryId?: string;
};
