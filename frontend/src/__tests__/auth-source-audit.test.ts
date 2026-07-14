import { readFileSync, readdirSync, statSync } from "node:fs";
import { join, relative } from "node:path";

function sourceFiles(directory: string): string[] {
  return readdirSync(directory).flatMap((entry) => {
    const path = join(directory, entry);
    if (entry === "__tests__" || entry === "node_modules" || entry === ".next") return [];
    if (statSync(path).isDirectory()) return sourceFiles(path);
    return /\.(ts|tsx)$/.test(entry) ? [path] : [];
  });
}

describe("browser token source audit", () => {
  it("keeps token material and refresh helpers out of client-marked modules", () => {
    const violations: string[] = [];
    for (const file of sourceFiles("src")) {
      const source = readFileSync(file, "utf8");
      if (!/^\s*["']use client["'];/m.test(source)) continue;
      // Static validation labels name backend fields but never read or hold token values.
      if (file.endsWith(join("i18n", "translations.ts"))) continue;

      const forbidden = [
        /\baccessToken\b/,
        /\brefreshToken\b/,
        /\bgetAccessToken\b/,
        /\brefreshAuth\b/,
        /\bauthHeaders\b/,
        /from\s+["'][^"']*auth-client["']/,
        /Authorization\s*[:=][^\n]*Bearer/,
      ];
      if (forbidden.some((pattern) => pattern.test(source))) {
        violations.push(relative(process.cwd(), file));
      }
    }
    expect(violations).toEqual([]);
  });
});
