import { readFileSync, existsSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

function readSrc(relPath: string) {
  return readFileSync(resolve(process.cwd(), `src/${relPath}`), "utf8");
}

describe("calendar and budgets feature boundaries", () => {
  it("exports CalendarScreen from features/calendar public entrypoint", () => {
    const indexSource = readSrc("features/calendar/index.ts");
    expect(indexSource).toMatch(/export\s+(\*|\{\s*CalendarScreen\s*\})\s+from\s+["']\.\/CalendarScreen["']/);
  });

  it("exports BudgetsScreen from features/budgets public entrypoint", () => {
    const indexSource = readSrc("features/budgets/index.ts");
    expect(indexSource).toMatch(/export\s+(\*|\{\s*BudgetsScreen\s*\})\s+from\s+["']\.\/BudgetsScreen["']/);
  });

  it("houses calendar business components under features/calendar/components", () => {
    expect(existsSync(resolve(process.cwd(), "src/features/calendar/components/CalendarDayCell.tsx"))).toBe(
      true,
    );
    expect(existsSync(resolve(process.cwd(), "src/features/calendar/components/CalendarWeekRow.tsx"))).toBe(
      true,
    );
    expect(existsSync(resolve(process.cwd(), "src/features/calendar/components/DayDetailPanel.tsx"))).toBe(
      true,
    );
    expect(
      existsSync(resolve(process.cwd(), "src/features/calendar/components/CalendarCellActivitySummary.tsx")),
    ).toBe(true);
  });

  it("uses bffRequest in features/calendar/api.ts and features/budgets/api.ts", () => {
    const calendarApi = readSrc("features/calendar/api.ts");
    expect(calendarApi).toMatch(/import\s+\{\s*bffRequest\s*\}\s+from\s+["'][^"']+\/bff-request["']/);
    expect(calendarApi).toContain("listCalendarMonth");
    expect(calendarApi).toContain("listCalendarDay");

    const budgetsApi = readSrc("features/budgets/api.ts");
    expect(budgetsApi).toMatch(/import\s+\{\s*bffRequest\s*\}\s+from\s+["'][^"']+\/bff-request["']/);
    expect(budgetsApi).toContain("listBudgets");
    expect(budgetsApi).toContain("saveBudget");
  });

  it("ensures screens do not import transport directly", () => {
    const calendarScreen = readSrc("features/calendar/CalendarScreen.tsx");
    expect(calendarScreen).not.toContain("localizedBffFetch");
    expect(calendarScreen).not.toContain("bffRequest");
    expect(calendarScreen).not.toContain("bffFetch");

    const budgetsScreen = readSrc("features/budgets/BudgetsScreen.tsx");
    expect(budgetsScreen).not.toContain("localizedBffFetch");
    expect(budgetsScreen).not.toContain("bffRequest");
    expect(budgetsScreen).not.toContain("bffFetch");
  });
});
