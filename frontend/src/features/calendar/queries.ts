import { useQuery } from "@tanstack/react-query";
import { getCalendarSummary, listCalendarDay, listCalendarMonth } from "./api";
import type { CalendarDayQuery, CalendarMonthQuery } from "./model";
import { calendarKeys } from "../../lib/query-keys";

export { calendarKeys };

export function useCalendarSummary(month: string, filters?: Omit<CalendarMonthQuery, "month">) {
  return useQuery({
    queryKey: calendarKeys.month(month, filters),
    queryFn: () =>
      filters && (filters.accountId || filters.type || filters.categoryId)
        ? listCalendarMonth({ month, ...filters })
        : getCalendarSummary(month),
    staleTime: 60 * 1000,
    enabled: Boolean(month),
  });
}

export function useCalendarDay(date: string, filters?: Omit<CalendarDayQuery, "date">) {
  return useQuery({
    queryKey: calendarKeys.day(date, filters),
    queryFn: () => listCalendarDay({ date, ...filters }),
    staleTime: 60 * 1000,
    enabled: Boolean(date),
  });
}
