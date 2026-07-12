import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const pages = ["accounts", "categories", "budgets", "calendar", "profile", "settings"];

describe("protected core page BFF source contracts", () => {
  it.each(pages)("routes every %s page request through the token-free BFF helper", (page) => {
    const source = readFileSync(resolve(process.cwd(), `src/app/(protected)/${page}/page.tsx`), "utf8");

    expect(source).toContain("bffFetch");
    expect(source).toContain("/api/bff");
    expect(source).not.toMatch(/getAccessToken|Authorization|NEXT_PUBLIC_API_BASE_URL/);
    expect(source).not.toMatch(/localizedFetch\s*\(/);
  });
});
