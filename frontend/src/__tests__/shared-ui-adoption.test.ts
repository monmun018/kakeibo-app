import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import ts from "typescript";
import { describe, expect, it } from "vitest";

function collectTsxFiles(dir: string): string[] {
  const results: string[] = [];
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry);
    if (statSync(full).isDirectory()) {
      results.push(...collectTsxFiles(full));
    } else if (full.endsWith(".tsx")) {
      results.push(full);
    }
  }
  return results;
}

function hasNativeSelect(content: string) {
  if (!content.includes("<select")) return false;
  const file = ts.createSourceFile("component.tsx", content, ts.ScriptTarget.Latest);
  function visit(node: ts.Node): boolean {
    if (ts.isJsxOpeningElement(node) || ts.isJsxSelfClosingElement(node)) {
      if (ts.isIdentifier(node.tagName) && node.tagName.text === "select") return true;
    }
    return ts.forEachChild(node, visit) ?? false;
  }
  return visit(file);
}

function source(path: string) {
  return readFileSync(join(process.cwd(), path), "utf8");
}

describe("Phase 3 shared UI adoption", () => {
  it("uses canonical primitives in Dashboard and Budgets", () => {
    const dashboard = source("src/features/analytics/components/DashboardClient.tsx");
    const budgets = source("src/features/budgets/BudgetsScreen.tsx");
    const budgetShared = source("src/features/budgets/components/BudgetCategoryShared.tsx");

    expect(dashboard).toContain("hooks/use-page-header");
    expect(dashboard).toContain("components/ui/transaction-row");
    expect(dashboard).toContain("components/ui/budget-progress");
    expect(dashboard).toContain("components/ui/empty-state");
    expect(budgets).toContain("./desktop/BudgetCard");
    expect(budgets).toContain("./mobile/BudgetCard");
    expect(budgetShared).toContain("components/ui/budget-progress");
  });

  it("uses canonical primitives in Transactions and Calendar", () => {
    const transactions = source("src/features/transactions/TransactionsScreen.tsx");
    const transactionsFeedList = source("src/features/transactions/components/TransactionsFeedList.tsx");
    const calendar = source("src/features/calendar/CalendarScreen.tsx");
    const dayDetail = source("src/features/calendar/components/DayDetailPanel.tsx");

    expect(transactions).toContain("hooks/use-page-header");
    expect(transactionsFeedList).toContain("components/ui/transaction-row");
    expect(transactions).toContain("components/ui/empty-state");
    expect(calendar).toContain("hooks/use-page-header");
    expect(dayDetail).toContain("ui/transaction-row");
    expect(dayDetail).toContain("ui/empty-state");
  });

  it("does not keep the legacy analytics implementation", () => {
    const legacyPaths = [
      "src/features/analytics/components/AccountBalances.tsx",
      "src/features/analytics/components/BudgetProgressCard.tsx",
      "src/features/analytics/components/CategoryDonut.tsx",
      "src/features/analytics/components/DailyCashflowChart.tsx",
      "src/features/analytics/components/DashboardFilters.tsx",
      "src/features/analytics/components/DashboardSummaryStrip.tsx",
      "src/features/analytics/components/KpiRow.tsx",
      "src/features/analytics/components/RecentActivityPanel.tsx",
      "src/features/analytics/components/UpcomingPanel.tsx",
      "src/features/analytics/dashboard-view-model.ts",
      "src/features/analytics/types.ts",
      "src/__tests__/dashboard-view-model.test.ts",
    ];

    expect(legacyPaths.filter((path) => existsSync(join(process.cwd(), path)))).toEqual([]);
  });

  it("only flags native select JSX, ignoring strings, comments and shared controls", () => {
    expect(hasNativeSelect("<select />")).toBe(true);
    expect(hasNativeSelect("<select><option /></select>")).toBe(true);
    expect(hasNativeSelect('// <select>\nconst tag = "<select>"; const field = <SelectField />;')).toBe(
      false,
    );
  });

  it("enforces SelectField instead of raw <select> elements across features/", () => {
    const featuresDir = join(process.cwd(), "src/features");
    const offenders: string[] = [];
    for (const file of collectTsxFiles(featuresDir)) {
      const content = readFileSync(file, "utf8");
      if (hasNativeSelect(content)) {
        offenders.push(file.replace(process.cwd() + "/", ""));
      }
    }
    expect(offenders).toEqual([]);
  });
});
