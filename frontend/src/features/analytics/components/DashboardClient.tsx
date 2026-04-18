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
          <h1 className="display-sm mt-3 text-white">Chào mừng bạn đến với Kakeibo</h1>
          <p className="body-md mt-3 max-w-2xl text-white/76">
            Hệ thống đang được kết nối với dữ liệu tài chính của bạn. Dưới đây là các khu vực tổng quan sẽ sớm được cập nhật.
          </p>
        </Surface>

        <div className="grid gap-4 lg:grid-cols-3">
          <PendingCard
            icon={<Wallet className="h-5 w-5" aria-hidden="true" />}
            title="Money state"
            description="Tổng tài sản ròng, thu nhập và chi tiêu của bạn."
          />
          <PendingCard
            icon={<BarChart3 className="h-5 w-5" aria-hidden="true" />}
            title="Trend & budgets"
            description="Biểu đồ dòng tiền và trạng thái ngân sách."
          />
          <PendingCard
            icon={<Clock3 className="h-5 w-5" aria-hidden="true" />}
            title="Recent activity"
            description="Các giao dịch gần đây và nhắc nhở rà soát."
          />
        </div>

        <EmptyState
          title="Đang chờ dữ liệu tổng quan"
          description="Hiện tại chúng tôi đang hoàn thiện các API tổng hợp dữ liệu để hiển thị các chỉ số tài chính của bạn tại đây."
          action={
            <Link
              href="/transactions"
              className="inline-flex items-center justify-center rounded-[14px] bg-[var(--color-primary-700)] px-4 py-2 text-sm font-semibold text-white transition hover:bg-[var(--color-primary-800)]"
            >
              Xem sổ giao dịch
            </Link>
          }
        />
      </div>
    </ProtectedShell>
  );
}
