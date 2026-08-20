import { useQuery } from "@tanstack/react-query";
import { fetchDashboardData } from "./api";
import type { MonthRange } from "./dashboard-overview-model";

export const analyticsKeys = {
  all: ["analytics"] as const,
  dashboard: (month: string) => [...analyticsKeys.all, "dashboard", month] as const,
};

export function useDashboardData(month: string, range: MonthRange) {
  return useQuery({
    queryKey: analyticsKeys.dashboard(month),
    queryFn: () => fetchDashboardData(month, range),
    staleTime: 60 * 1000,
  });
}
