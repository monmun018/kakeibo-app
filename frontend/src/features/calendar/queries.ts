import { useQuery } from "@tanstack/react-query";
import { getCalendarSummary, listCalendarDay, listCalendarMonth } from "./api";
import type { CalendarDayQuery, CalendarMonthQuery } from "./model";

export const calendarKeys = {
  all: ["calendar"] as const,
  month: (month: string, filters?: Omit<CalendarMonthQuery, "month">) =>
    filters && (filters.accountId || filters.type || filters.categoryId)
      ? ([...calendarKeys.all, "month", month, filters] as const)
      : ([...calendarKeys.all, "month", month] as const),
  day: (date: string, filters?: Omit<CalendarDayQuery, "date">) =>
    filters && (filters.accountId || filters.type || filters.categoryId)
      ? ([...calendarKeys.all, "day", date, filters] as const)
      : ([...calendarKeys.all, "day", date] as const),
};

export function useCalendarSummary(
  month: string,
  filters?: Omit<CalendarMonthQuery, "month">,
) {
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

export function useCalendarDay(
  date: string,
  filters?: Omit<CalendarDayQuery, "date">,
) {
  return useQuery({
    queryKey: calendarKeys.day(date, filters),
    queryFn: () => listCalendarDay({ date, ...filters }),
    staleTime: 60 * 1000,
    enabled: Boolean(date),
  });
}
