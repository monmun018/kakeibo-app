export type CalendarFilterKeyInput = {
  accountId?: string;
  type?: string;
  categoryId?: string;
};

export const accountsKeys = {
  all: ["accounts"] as const,
  list: (status?: "active" | "archived" | "all") => [...accountsKeys.all, "list", status ?? "all"] as const,
  preview: (id: string) => [...accountsKeys.all, "preview", id] as const,
};

export const analyticsKeys = {
  all: ["analytics"] as const,
  dashboard: (month: string) => [...analyticsKeys.all, "dashboard", month] as const,
};

export const budgetsKeys = {
  all: ["budgets"] as const,
  byMonth: (month: string) => [...budgetsKeys.all, "month", month] as const,
};

export const calendarKeys = {
  all: ["calendar"] as const,
  month: <T extends CalendarFilterKeyInput>(month: string, filters?: T) =>
    filters && (filters.accountId || filters.type || filters.categoryId)
      ? ([...calendarKeys.all, "month", month, filters] as const)
      : ([...calendarKeys.all, "month", month] as const),
  day: <T extends CalendarFilterKeyInput>(date: string, filters?: T) =>
    filters && (filters.accountId || filters.type || filters.categoryId)
      ? ([...calendarKeys.all, "day", date, filters] as const)
      : ([...calendarKeys.all, "day", date] as const),
};

export const categoriesKeys = {
  all: ["categories"] as const,
  list: () => [...categoriesKeys.all, "list"] as const,
};

export const profileKeys = {
  all: ["profile"] as const,
  me: () => [...profileKeys.all, "me"] as const,
};

export const settingsKeys = {
  all: ["settings"] as const,
  user: () => [...settingsKeys.all, "user"] as const,
};

export const transactionsKeys = {
  all: ["transactions"] as const,
  lists: () => [...transactionsKeys.all, "list"] as const,
  list: <T extends object>(filters?: T) =>
    filters
      ? ([...transactionsKeys.all, "list", filters] as const)
      : ([...transactionsKeys.all, "list"] as const),
  details: () => [...transactionsKeys.all, "detail"] as const,
  detail: (id: string) => [...transactionsKeys.all, "detail", id] as const,
};
