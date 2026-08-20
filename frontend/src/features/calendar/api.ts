import { bffRequest } from "../../lib/bff-request";
import type {
  CalendarDayQuery,
  CalendarDayResponse,
  CalendarMonthQuery,
  CalendarMonthResponse,
} from "./model";

export async function listCalendarMonth(params: CalendarMonthQuery): Promise<CalendarMonthResponse> {
  const query = new URLSearchParams({ month: params.month });
  if (params.accountId) query.set("accountId", params.accountId);
  if (params.type) query.set("type", params.type);
  if (params.categoryId) query.set("categoryId", params.categoryId);

  return bffRequest<CalendarMonthResponse>(`/reports/calendar-month?${query.toString()}`);
}

export async function listCalendarDay(params: CalendarDayQuery): Promise<CalendarDayResponse> {
  const query = new URLSearchParams({ date: params.date });
  if (params.accountId) query.set("accountId", params.accountId);
  if (params.type) query.set("type", params.type);
  if (params.categoryId) query.set("categoryId", params.categoryId);

  return bffRequest<CalendarDayResponse>(`/reports/calendar-day?${query.toString()}`);
}

export async function getCalendarSummary(month: string): Promise<CalendarMonthResponse> {
  return listCalendarMonth({ month });
}

