import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

function source(path: string) {
  return readFileSync(join(process.cwd(), path), "utf8");
}

describe("Phase 3 shared UI adoption", () => {
  it("uses canonical primitives in Dashboard and Budgets", () => {
    const dashboard = source("src/features/analytics/components/DashboardClient.tsx");
    const budgets = source("src/app/(protected)/budgets/page.tsx");

    expect(dashboard).toContain('components/ui/page-header');
    expect(dashboard).toContain('components/ui/transaction-row');
    expect(dashboard).toContain('components/ui/budget-progress');
    expect(dashboard).toContain('components/ui/empty-state');
    expect(budgets).toContain('components/ui/budget-progress');
  });

  it("uses canonical primitives in Transactions and Calendar", () => {
    const transactions = source("src/app/(protected)/transactions/page.tsx");
    const calendar = source("src/app/(protected)/calendar/page.tsx");
    const dayDetail = source("src/components/calendar/DayDetailPanel.tsx");

    expect(transactions).toContain('components/ui/page-header');
    expect(transactions).toContain('components/ui/transaction-row');
    expect(transactions).toContain('components/ui/empty-state');
    expect(calendar).toContain('components/ui/page-header');
    expect(dayDetail).toContain('ui/transaction-row');
    expect(dayDetail).toContain('ui/empty-state');
  });
});
