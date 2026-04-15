"use client";

import Link from "next/link";
import { BarChart3, Clock3, Wallet } from "lucide-react";
import { ProtectedShell } from "../../../components/protected-shell";
import { EmptyState } from "../../../components/ui/empty-state";
import { Surface } from "../../../components/ui/surface";

function PendingCard({
  icon,
  title,
  description,
}: {
  icon: React.ReactNode;
  title: string;
  description: string;
}) {
  return (
    <Surface variant="muted" padding="lg" className="rounded-[22px]">
      <div className="inline-flex h-11 w-11 items-center justify-center rounded-[14px] bg-[var(--color-surface-default)] text-[var(--color-primary-700)] shadow-[var(--shadow-soft)]">
        {icon}
      </div>
      <p className="title-sm mt-4 text-[var(--color-text-strong)]">{title}</p>
      <p className="body-md mt-2 text-[var(--color-text-muted)]">{description}</p>
    </Surface>
  );
}

export function DashboardClient() {
  return (
    <ProtectedShell title="Dashboard" hideContentHeader>
      <div className="space-y-5">
        <Surface
          padding="lg"
          className="rounded-[28px] bg-[linear-gradient(135deg,var(--color-primary-950)_0%,var(--color-primary-700)_100%)] text-white shadow-[0_18px_40px_rgba(13,54,44,0.18)]"
        >
          <p className="body-sm font-medium text-[var(--color-primary-200)]/82">Dashboard</p>
          <h1 className="display-sm mt-3 text-white">Dữ liệu tổng quan đang chờ backend</h1>
          <p className="body-md mt-3 max-w-2xl text-white/76">
            Dashboard đã bỏ hoàn toàn sample data. Hiện tại màn này chưa gọi API và đang giữ trạng thái chờ cho đến khi
            backend sẵn sàng các endpoint tổng hợp số liệu.
          </p>
        </Surface>

        <div className="grid gap-4 lg:grid-cols-3">
          <PendingCard
            icon={<Wallet className="h-5 w-5" aria-hidden="true" />}
            title="Money state"
            description="Sẽ hiển thị tổng tài sản ròng, thu nhập, chi tiêu và trạng thái tài chính theo kỳ."
          />
          <PendingCard
            icon={<BarChart3 className="h-5 w-5" aria-hidden="true" />}
            title="Trend & budgets"
            description="Sẽ nối biểu đồ dòng tiền, phân bổ danh mục và tiến độ ngân sách khi API tổng hợp sẵn sàng."
          />
          <PendingCard
            icon={<Clock3 className="h-5 w-5" aria-hidden="true" />}
            title="Recent activity"
            description="Sẽ bổ sung giao dịch cần rà soát và các nhắc việc gần đây sau khi chốt shape response."
          />
        </div>

        <EmptyState
          title="Backend dashboard API chưa được nối"
          description="Ghi chú kỹ thuật: frontend đang cố ý không dùng mock/sample data cho dashboard. Khi backend có endpoint, chỉ cần nối data thật vào màn này."
          action={
            <Link
              href="/transactions"
              className="inline-flex items-center justify-center rounded-[14px] bg-[var(--color-primary-700)] px-4 py-2 text-sm font-semibold text-white transition hover:bg-[var(--color-primary-800)]"
            >
              Mở giao dịch
            </Link>
          }
        />
      </div>
    </ProtectedShell>
  );
}
