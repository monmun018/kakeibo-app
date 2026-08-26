import { Suspense } from "react";
import { DashboardClient, DashboardSkeleton } from "../../../features/analytics";

export default function DashboardPage() {
  return (
    <Suspense fallback={<DashboardSkeleton />}>
      <DashboardClient />
    </Suspense>
  );
}
