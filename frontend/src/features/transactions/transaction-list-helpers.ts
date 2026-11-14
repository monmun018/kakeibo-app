import { shiftDateKey, toDateInputValue } from "../../lib/date-utils";
import type { CategoryOption } from "../categories";
import type { TransactionFormModel } from "./components/TransactionFormFields";
import type { Transaction, TransactionType } from "./model";

export const MAX_PAGE_SIZE = 100;
export const DEFAULT_PAGE_SIZE = 10;

export function currentDateInput() {
  return toDateInputValue();
}

export function toInputDate(value?: string) {
  if (!value) return "";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "";
  return toDateInputValue(d);
}

export function toEditorForm(transaction: Transaction): TransactionFormModel {
  return {
    type: transaction.type,
    accountId: transaction.accountId || "",
    toAccountId: transaction.toAccountId || "",
    categoryId: transaction.categoryId || "",
    amount: String(Math.abs(transaction.amount ?? 0)),
    txnDate: toInputDate(transaction.txnDate),
    note: transaction.note || "",
  };
}

export function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

export function getCompatibleCategoryId(
  categories: CategoryOption[],
  categoryId: string,
  targetType: "" | TransactionType,
): string {
  if (!categoryId) return "";
  if (targetType === "transfer") return "";
  if (categories.length === 0) {
    return targetType === "" ? categoryId : "";
  }
  const category = categories.find((c) => c.id === categoryId);
  if (!category) return "";
  if (targetType === "income" && category.type !== "income") return "";
  if (targetType === "expense" && category.type !== "expense") return "";
  return categoryId;
}

export function parseUrlState(searchParams: {
  get(name: string): string | null;
  has(name: string): boolean;
}) {
  const recognizedKeys = [
    "from",
    "to",
    "accountId",
    "categoryId",
    "type",
    "query",
    "page",
    "size",
    "highlight",
  ];
  const hasRecognizedKey = recognizedKeys.some((key) => searchParams.has(key));
  if (!hasRecognizedKey) {
    return null;
  }

  const from = searchParams.get("from") || "";
  const to = searchParams.get("to") || "";
  const accountId = searchParams.get("accountId") || "";
  const rawType = searchParams.get("type");
  const type: "" | TransactionType =
    rawType === "income" || rawType === "expense" || rawType === "transfer" ? rawType : "";
  const rawCategoryId = searchParams.get("categoryId") || "";
  const categoryId = type === "transfer" ? "" : rawCategoryId;
  const query = searchParams.get("query") || "";
  const highlight = searchParams.get("highlight") || "";

  const rawPage = searchParams.get("page");
  const parsedPage = rawPage ? parseInt(rawPage, 10) : 0;
  const page = Number.isInteger(parsedPage) && parsedPage >= 0 ? parsedPage : 0;

  const rawSize = searchParams.get("size");
  const parsedSize = rawSize ? parseInt(rawSize, 10) : DEFAULT_PAGE_SIZE;
  const size =
    Number.isInteger(parsedSize) && parsedSize > 0 ? Math.min(parsedSize, MAX_PAGE_SIZE) : DEFAULT_PAGE_SIZE;

  let choice: "all" | "1m" | "3m" | "custom" = "all";
  if (from || to) {
    const today = currentDateInput();
    if (from === shiftDateKey(today, -30) && to === today) {
      choice = "1m";
    } else if (from === shiftDateKey(today, -90) && to === today) {
      choice = "3m";
    } else {
      choice = "custom";
    }
  }

  return {
    from,
    to,
    choice,
    accountId,
    categoryId,
    type,
    query,
    page,
    size,
    highlight,
  };
}

export function buildTransactionsUrl(params: {
  page: number;
  size: number;
  from?: string;
  to?: string;
  accountId?: string;
  categoryId?: string;
  type?: "" | TransactionType;
  query?: string;
}) {
  const sp = new URLSearchParams();
  if (params.page > 0) sp.set("page", String(params.page));
  if (params.size !== 10) sp.set("size", String(params.size));
  if (params.from) sp.set("from", params.from);
  if (params.to) sp.set("to", params.to);
  if (params.accountId) sp.set("accountId", params.accountId);
  if (params.type && params.type !== "transfer" && params.categoryId) {
    sp.set("categoryId", params.categoryId);
  } else if (!params.type && params.categoryId) {
    sp.set("categoryId", params.categoryId);
  }
  if (params.type) sp.set("type", params.type);
  if (params.query) sp.set("query", params.query);

  const qs = sp.toString();
  return qs ? `/transactions?${qs}` : "/transactions";
}
