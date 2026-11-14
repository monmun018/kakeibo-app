import { startOfMonth } from "date-fns";
import { parseDateKey, shiftDateKey, toDateKey } from "../../lib/date-utils";
import { formatMoney, formatNumberAmount } from "../../lib/money-format";
import type { Transaction } from "../transactions";
import type { CalendarDayItem } from "./model";
import type { DayDetailItem } from "./components/DayDetailPanel";

export type CalendarViewMode = "month" | "week" | "day";
export type CalendarTypeFilter = "" | "income" | "expense" | "transfer";

export const CALENDAR_STATE_PATH = "/calendar";
export const CALENDAR_HINT_KEY = "calendar:hint:dblclick";
export const CALENDAR_DESKTOP_MEDIA_QUERY = "(min-width: 1024px)";

export function toMonthKey(date: Date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  return `${y}-${m}`;
}

export function shiftDate(key: string, delta: number) {
  return shiftDateKey(key, delta);
}

export function formatCalendarAmount(value: number, currency?: string) {
  return currency ? formatMoney(Number(value || 0), currency) : formatNumberAmount(Number(value || 0));
}

export function generateCalendarCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

export function todayKey() {
  return toDateKey(new Date());
}

export function weekdayNames(locale: string) {
  const start = new Date(2024, 0, 7);
  return Array.from({ length: 7 }).map((_, idx) => {
    const d = new Date(start);
    d.setDate(start.getDate() + idx);
    return d.toLocaleDateString(locale, { weekday: "short" });
  });
}

export function monthGrid(monthDate: Date) {
  const start = startOfMonth(monthDate);
  const gridStart = new Date(start);
  gridStart.setDate(start.getDate() - start.getDay());
  return Array.from({ length: 42 }).map((_, idx) => {
    const d = new Date(gridStart);
    d.setDate(gridStart.getDate() + idx);
    return d;
  });
}

export function weekDays(selectedKey: string) {
  const selected = parseDateKey(selectedKey);
  const start = new Date(selected);
  start.setDate(selected.getDate() - selected.getDay());
  return Array.from({ length: 7 }).map((_, idx) => {
    const d = new Date(start);
    d.setDate(start.getDate() + idx);
    return d;
  });
}

export function mapCalendarDayItemToTransaction(item: CalendarDayItem | DayDetailItem): Transaction {
  return {
    transactionId: item.id,
    type: item.type,
    amount: Math.abs(item.amount),
    currency: item.currency,
    txnDate: item.txnDate,
    accountId: item.accountId,
    toAccountId: item.toAccountId,
    categoryId: item.categoryId,
    note: item.note,
    originKind: item.originKind,
    originAccountName: item.originAccountName,
    originTransferDirection: item.originTransferDirection,
    postingStatus: "postingStatus" in item ? item.postingStatus : undefined,
  };
}
