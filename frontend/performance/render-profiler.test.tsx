import React, { Profiler, type ProfilerOnRenderCallback } from "react";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterAll, describe, expect, it, vi } from "vitest";
import fs from "node:fs";
// @ts-expect-error The benchmark config resolves this alias to each historical worktree.
import { MobileBottomNavigation } from "@profile/components/mobile-bottom-navigation";
// @ts-expect-error Historical source is deliberately outside the application tsconfig.
import { TransactionsFilter } from "@profile/features/transactions/components/TransactionsFilter";
// @ts-expect-error Historical source is deliberately outside the application tsconfig.
import { ExportScreen } from "@profile/features/export/ExportScreen";

const fixtures = vi.hoisted(() => ({
  accounts: [{ id: "acc-1", name: "Cash", type: "cash", currency: "JPY" }],
  categories: [{ id: "cat-1", name: "Food", type: "expense" }],
  notifications: [] as string[],
  job: {
    jobId: "00000000-0000-7000-8000-000000000501",
    exportType: "TRANSACTIONS",
    format: "CSV",
    scope: "FILTERED",
    status: "COMPLETED",
    rowCount: 42,
    fileSizeBytes: 2048,
    createdAt: "2026-10-29T00:00:00Z",
    expiresAt: "2026-10-30T00:00:00Z",
  },
}));

vi.mock("next/link", () => ({
  default: ({ children, ...props }: React.AnchorHTMLAttributes<HTMLAnchorElement>) => (
    <a {...props}>{children}</a>
  ),
}));
vi.mock("@profile/components/i18n-provider", () => ({
  useI18n: () => ({ t: (key: string) => key, lang: "en" }),
}));
vi.mock("@profile/components/notification-center/notification-center-provider", () => ({
  useNotificationCenter: () => ({ unreadCount: 0 }),
}));
vi.mock("@profile/components/notification-provider", () => {
  // The real provider memoizes this object. Its identity is an effect dependency
  // in the baseline; returning a fresh mock object would manufacture a fetch loop.
  const notification = {
    success: (message: string) => fixtures.notifications.push(message),
    error: (message: string) => {
      throw new Error(message);
    },
    info: vi.fn(),
  };
  return { useNotification: () => notification };
});
vi.mock("@profile/features/accounts", () => ({
  useAccounts: () => ({ data: fixtures.accounts }),
  listAccounts: async () => fixtures.accounts,
}));
vi.mock("@profile/features/categories", () => ({
  useCategories: () => ({ data: fixtures.categories }),
  listCategories: async () => fixtures.categories,
}));
vi.mock("@profile/features/export/api", () => ({
  listExportJobs: async () => ({ items: [fixtures.job] }),
  createTransactionExport: async () => ({ ...fixtures.job, status: "QUEUED" }),
  getExportJob: vi.fn(async () => ({ ...fixtures.job })),
  downloadExportArtifact: vi.fn(),
}));
// @ts-expect-error See benchmark source alias above.
import { getExportJob } from "@profile/features/export/api";

type Commit = { phase: string; actualDuration: number; state: string };
type Sample = { scenario: string; commits: Commit[] };
const samples: Sample[] = [];
const sampleCount = Number(process.env.PROFILE_SAMPLES || 20);
const warmupCount = Number(process.env.PROFILE_WARMUP || 5);

// Fake only scheduling APIs: performance.now stays real for React's duration measurements.
async function flush(milliseconds = 0) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(milliseconds);
  });
}

function record(scenario: string, container: HTMLElement) {
  const sample: Sample = { scenario, commits: [] };
  const onRender: ProfilerOnRenderCallback = (_id, phase, actualDuration) => {
    const select = container.querySelector<HTMLSelectElement>("#filter-account-select");
    sample.commits.push({
      phase,
      actualDuration,
      state: select
        ? `account=${select.value}`
        : (document.querySelector('[role="dialog"]')?.textContent || container.textContent || "")
            .replace(/\s+/g, " ")
            .trim(),
    });
  };
  return { sample, onRender };
}

describe("historical component render profiling", () => {
  it("requires enough samples and warmups", () => {
    expect(Number.isInteger(sampleCount) && sampleCount >= 5).toBe(true);
    expect(Number.isInteger(warmupCount) && warmupCount >= 1).toBe(true);
  });

  for (const scenario of ["mobile-route-change", "filter-props-change", "export-mount-and-poll"] as const) {
    it(scenario, async () => {
      for (let iteration = -warmupCount; iteration < sampleCount; iteration++) {
        vi.useFakeTimers({
          toFake: [
            "setTimeout",
            "clearTimeout",
            "setInterval",
            "clearInterval",
            "requestAnimationFrame",
            "cancelAnimationFrame",
          ],
        });
        fixtures.notifications.length = 0;
        vi.mocked(getExportJob)
          .mockReset()
          .mockResolvedValueOnce({ ...fixtures.job, status: "PROCESSING" })
          .mockResolvedValue({ ...fixtures.job });
        const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
        const container = document.createElement("div");
        document.body.appendChild(container);
        const { sample, onRender } = record(scenario, container);
        const wrap = (child: React.ReactNode) => (
          <QueryClientProvider client={client}>
            <Profiler id={scenario} onRender={onRender}>
              {child}
            </Profiler>
          </QueryClientProvider>
        );
        try {
          if (scenario === "mobile-route-change") {
            const view = render(wrap(<MobileBottomNavigation pathname="/dashboard" />), { container });
            fireEvent.click(screen.getByRole("button", { name: "shell.more" }));
            await flush(500);
            expect(screen.getByRole("dialog")).toBeInTheDocument();
            // Measure only the route update, excluding initial mount and opening the menu.
            sample.commits.length = 0;
            view.rerender(wrap(<MobileBottomNavigation pathname="/accounts" />));
            await flush(500);
            expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
            view.rerender(wrap(<MobileBottomNavigation pathname="/dashboard" />));
            await flush(500);
            expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
          } else if (scenario === "filter-props-change") {
            const props = {
              initialChoice: "all",
              initialFrom: "",
              initialTo: "",
              initialType: "expense",
              initialAccountId: "",
              onApply: vi.fn(),
            };
            const view = render(wrap(<TransactionsFilter {...props} />), { container });
            await flush();
            sample.commits.length = 0;
            view.rerender(wrap(<TransactionsFilter {...props} initialAccountId="acc-1" />));
            await flush();
            expect(container.querySelector("#filter-account-select")).toHaveValue("acc-1");
            fireEvent.click(screen.getByRole("button", { name: "filters.apply" }));
            expect(props.onApply).toHaveBeenCalledWith(expect.objectContaining({ accountId: "acc-1" }));
          } else {
            render(wrap(<ExportScreen />), { container });
            await flush(10);
            expect(screen.getByText("Cash (JPY)")).toBeInTheDocument();
            expect(screen.getByText("42")).toBeInTheDocument();
            fireEvent.click(screen.getByText("Bắt đầu xuất dữ liệu"));
            // Let the queued-job promise commit before advancing its polling interval.
            await flush(10);
            await flush(2100);
            await flush(10);
            await flush(2100);
            expect(screen.getByText("File đã sẵn sàng để tải xuống!")).toBeInTheDocument();
            expect(fixtures.notifications).toContain("Export hoàn tất: 42 giao dịch.");
            const completedPollCount = vi.mocked(getExportJob).mock.calls.length;
            await flush(6000);
            expect(vi.mocked(getExportJob).mock.calls.length).toBe(completedPollCount);
          }
          expect(sample.commits.length).toBeGreaterThan(0);
          expect(
            sample.commits.every(
              (commit) => Number.isFinite(commit.actualDuration) && commit.actualDuration >= 0,
            ),
          ).toBe(true);
          if (iteration >= 0) samples.push(sample);
        } finally {
          cleanup();
          client.clear();
          container.remove();
          vi.clearAllTimers();
          vi.useRealTimers();
        }
      }
    });
  }
});

afterAll(() => {
  if (process.env.PROFILE_OUTPUT)
    fs.writeFileSync(
      process.env.PROFILE_OUTPUT,
      JSON.stringify({ sampleCount, warmupCount, samples }, null, 2),
    );
});
