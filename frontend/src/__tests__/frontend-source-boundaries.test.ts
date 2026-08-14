import fs from "node:fs";
import path from "node:path";
import ts from "typescript";
import { describe, expect, it } from "vitest";

const SRC = path.resolve(__dirname, "..");

const SOURCE_EXTENSIONS = new Set([".ts", ".tsx"]);

const LEGACY_PATTERNS = [
  /\blocalizedBffFetch\b/,
  /\bbffFetch\s*\(/,
  /async\s+function\s+request\s*</,
  /const\s+request\s*=\s*useCallback/,
  /\bfetch\s*\(\s*["'`]\/api\/bff/,
];

// Step 2: Populate LEGACY_TRANSPORT_CONSUMERS with the exact set of 14 legacy consumers
const LEGACY_TRANSPORT_CONSUMERS = new Set<string>([
  "app/(protected)/accounts/page.tsx",
  "app/(protected)/budgets/page.tsx",
  "app/(protected)/calendar/page.tsx",
  "app/(protected)/categories/page.tsx",
  "app/(protected)/profile/page.tsx",
  "app/(protected)/settings/page.tsx",
  "app/(protected)/tools/import-pdf/history/[fileId]/page.tsx",
  "app/(protected)/tools/import-pdf/history/page.tsx",
  "app/(protected)/tools/receipt-ocr/api.ts",
  "app/(protected)/transactions/new/page.tsx",
  "app/(protected)/transactions/page.tsx",
  "features/analytics/components/DashboardClient.tsx",
  "features/import-pdf/PdfImportFlow.tsx",
  "features/mail-import/api.ts",
]);

function slash(value: string): string {
  return value.split(path.sep).join("/");
}

function relative(file: string): string {
  return slash(path.relative(SRC, file));
}

function walk(directory: string): string[] {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const absolute = path.join(directory, entry.name);
    if (entry.isDirectory()) {
      if (entry.name === "__tests__") return [];
      return walk(absolute);
    }
    const ext = path.extname(entry.name);
    if (SOURCE_EXTENSIONS.has(ext)) {
      const rel = relative(absolute);
      if (
        rel.endsWith(".test.ts") ||
        rel.endsWith(".test.tsx") ||
        rel.endsWith(".spec.ts") ||
        rel.endsWith(".spec.tsx")
      ) {
        return [];
      }
      return [absolute];
    }
    return [];
  });
}

function sourceFile(file: string, source = fs.readFileSync(file, "utf8")): ts.SourceFile {
  return ts.createSourceFile(
    file,
    source,
    ts.ScriptTarget.Latest,
    true,
    file.endsWith("x") ? ts.ScriptKind.TSX : ts.ScriptKind.TS,
  );
}

function isServerOnlyOrRouteHandler(relPath: string, content: string): boolean {
  if (relPath.startsWith("app/api/") || /(^|\/)route\.[jt]sx?$/.test(relPath)) {
    return true;
  }
  const parsed = sourceFile(relPath, content);
  return parsed.statements.some(
    (statement) =>
      ts.isImportDeclaration(statement) &&
      ts.isStringLiteral(statement.moduleSpecifier) &&
      statement.moduleSpecifier.text === "server-only",
  );
}

function isExcludedFromLegacyAudit(relPath: string, content: string): boolean {
  if (relPath === "lib/bff-fetch.ts" || relPath === "lib/bff-request.ts") {
    return true;
  }
  return isServerOnlyOrRouteHandler(relPath, content);
}

function moduleSpecifiersFromSource(parsed: ts.SourceFile): string[] {
  const found: string[] = [];
  function visit(node: ts.Node) {
    if (
      (ts.isImportDeclaration(node) || ts.isExportDeclaration(node)) &&
      node.moduleSpecifier &&
      ts.isStringLiteral(node.moduleSpecifier)
    ) {
      found.push(node.moduleSpecifier.text);
    }
    if (
      ts.isCallExpression(node) &&
      node.arguments.length === 1 &&
      ts.isStringLiteral(node.arguments[0])
    ) {
      if (
        node.expression.kind === ts.SyntaxKind.ImportKeyword ||
        (ts.isIdentifier(node.expression) && node.expression.text === "require")
      ) {
        found.push(node.arguments[0].text);
      }
    }
    ts.forEachChild(node, visit);
  }
  visit(parsed);
  return found;
}

function isFeatureApiModule(relativePath: string): boolean {
  return /^features\/[^/]+\/(?:api\.ts|api\/.*\.ts|[^/]*-api\.ts)$/.test(relativePath);
}

function isBffRequestImport(fromRelPath: string, specifier: string): boolean {
  if (specifier === "@/lib/bff-request" || specifier === "@/lib/bff-request.ts") {
    return true;
  }
  if (specifier.startsWith(".")) {
    const fromDir = path.dirname(fromRelPath);
    const resolvedRel = slash(path.normalize(path.join(fromDir, specifier)));
    return resolvedRel === "lib/bff-request" || resolvedRel === "lib/bff-request.ts";
  }
  return false;
}

function importsFeature(fromRelPath: string, specifier: string): boolean {
  if (specifier.startsWith("@/features/") || specifier === "@/features") {
    return true;
  }
  if (specifier.startsWith(".")) {
    const fromDir = path.dirname(fromRelPath);
    const resolvedRel = slash(path.normalize(path.join(fromDir, specifier)));
    return resolvedRel.startsWith("features/") || resolvedRel === "features";
  }
  return false;
}

describe("frontend source boundaries", () => {
  const allProductionSourceFiles = walk(SRC);

  it("locks the shrinking legacy transport inventory", () => {
    expect(LEGACY_TRANSPORT_CONSUMERS.size).toBe(14);
    const actualLegacyConsumers: string[] = [];

    for (const absolutePath of allProductionSourceFiles) {
      const relPath = relative(absolutePath);
      const content = fs.readFileSync(absolutePath, "utf8");

      if (isExcludedFromLegacyAudit(relPath, content)) {
        continue;
      }

      const hasLegacyPattern = LEGACY_PATTERNS.some((pattern) => pattern.test(content));
      if (hasLegacyPattern) {
        actualLegacyConsumers.push(relPath);
      }
    }

    actualLegacyConsumers.sort();
    const allowlist = Array.from(LEGACY_TRANSPORT_CONSUMERS).sort();

    expect(actualLegacyConsumers).toEqual(allowlist);

    for (const path of allowlist) {
      expect(actualLegacyConsumers, `stale exemption: ${path}`).toContain(path);
    }
  });

  it("restricts production imports of bffRequest to feature API modules", () => {
    const invalidConsumers: string[] = [];

    for (const absolutePath of allProductionSourceFiles) {
      const relPath = relative(absolutePath);
      if (relPath === "lib/bff-request.ts") {
        continue;
      }

      const parsed = sourceFile(absolutePath);
      const specifiers = moduleSpecifiersFromSource(parsed);

      const importsBffRequest = specifiers.some((spec) => isBffRequestImport(relPath, spec));
      if (importsBffRequest && !isFeatureApiModule(relPath)) {
        invalidConsumers.push(relPath);
      }
    }

    expect(
      invalidConsumers,
      `bffRequest imported outside feature API modules: ${invalidConsumers.join(", ")}`,
    ).toEqual([]);
  });

  it("prevents components/ui from importing features", () => {
    const uiFiles = allProductionSourceFiles.filter((file) =>
      relative(file).startsWith("components/ui/"),
    );
    const violations: string[] = [];

    for (const absolutePath of uiFiles) {
      const relPath = relative(absolutePath);
      const parsed = sourceFile(absolutePath);
      const specifiers = moduleSpecifiersFromSource(parsed);

      for (const spec of specifiers) {
        if (importsFeature(relPath, spec)) {
          violations.push(`${relPath} imports ${spec}`);
        }
      }
    }

    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("prevents lib from importing features", () => {
    const libFiles = allProductionSourceFiles.filter((file) =>
      relative(file).startsWith("lib/"),
    );
    const violations: string[] = [];

    for (const absolutePath of libFiles) {
      const relPath = relative(absolutePath);
      const parsed = sourceFile(absolutePath);
      const specifiers = moduleSpecifiersFromSource(parsed);

      for (const spec of specifiers) {
        if (importsFeature(relPath, spec)) {
          violations.push(`${relPath} imports ${spec}`);
        }
      }
    }

    expect(violations, violations.join("\n")).toEqual([]);
  });
});
