import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("protected core page BFF source contracts", () => {
  it("routes profile through a thin server route wrapper rendering ProfileScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/profile/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{\s*ProfileScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/profile["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+ProfilePage\(\)\s*\{\s*return\s*<ProfileScreen\s*\/>;?\s*\}/,
    );
  });

  it("routes settings through a thin server route wrapper rendering SettingsScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/settings/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{\s*SettingsScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/settings["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+SettingsPage\(\)\s*\{\s*return\s*<SettingsScreen\s*\/>;?\s*\}/,
    );
  });

  it("routes calendar through a thin server route wrapper rendering CalendarScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/calendar/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{\s*CalendarScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/calendar["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+CalendarPage\(\)\s*\{\s*return\s*<CalendarScreen\s*\/>;?\s*\}/,
    );
  });

  it("routes budgets through a thin server route wrapper rendering BudgetsScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/budgets/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{\s*BudgetsScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/budgets["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+BudgetsPage\(\)\s*\{\s*return\s*<BudgetsScreen\s*\/>;?\s*\}/,
    );
  });

  it("routes accounts through a thin server route wrapper rendering AccountsScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/accounts/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{\s*AccountsScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/accounts["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+AccountsPage\(\)\s*\{\s*return\s*<AccountsScreen\s*\/>;?\s*\}/,
    );
  });

  it("routes categories through a thin server route wrapper rendering CategoriesScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/categories/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{\s*CategoriesScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/categories["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+CategoriesPage\(\)\s*\{\s*return\s*<CategoriesScreen\s*\/>;?\s*\}/,
    );
  });

  it("routes transactions list through a thin server route wrapper rendering TransactionsScreen", () => {
    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/transactions/page.tsx"), "utf8");
    expect(source).toMatch(
      /import\s+\{[^}]*TransactionsScreen[^}]*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/transactions["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+TransactionsPage\(\)\s*\{/,
    );
    expect(source).toMatch(/\bTransactionsScreen\b/);
  });

  it("routes rapid-capture new transaction through a thin server route wrapper rendering NewTransactionScreen", () => {
    const source = readFileSync(
      resolve(process.cwd(), "src/app/(protected)/transactions/new/page.tsx"),
      "utf8",
    );
    expect(source).toMatch(
      /import\s+\{\s*NewTransactionScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/\.\.\/features\/transactions["']/,
    );
    expect(source).not.toContain('"use client"');
    expect(source).not.toContain("'use client'");
    expect(source).not.toContain("localizedBffFetch");
    expect(source).not.toContain("/api/bff");
    expect(source).toMatch(
      /export\s+default\s+function\s+NewTransactionPage\(\)\s*\{\s*return\s*<NewTransactionScreen\s*\/>;?\s*\}/,
    );
  });
});
