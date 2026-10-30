import { useQuery } from "@tanstack/react-query";
import { fetchDashboardData } from "./api";
import type { MonthRange } from "./dashboard-overview-model";
import { analyticsKeys } from "../../lib/query-keys";

export { analyticsKeys };

export function useDashboardData(month: string, range: MonthRange) {
  return useQuery({
    queryKey: analyticsKeys.dashboard(month),
    queryFn: () => fetchDashboardData(month, range),
    staleTime: 60 * 1000,
  });
}
