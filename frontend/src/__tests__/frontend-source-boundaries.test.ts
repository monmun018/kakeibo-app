import fs from "node:fs";
import path from "node:path";
import * as ts from "typescript";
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

// Legacy transport consumers allowlist (exactly 0)
const LEGACY_TRANSPORT_CONSUMERS = new Set<string>([]);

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
    if (ts.isCallExpression(node) && node.arguments.length === 1 && ts.isStringLiteral(node.arguments[0])) {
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

function resolveFeatureImportTarget(fromRelPath: string, specifier: string): string | null {
  if (specifier.startsWith("@/features/")) {
    return specifier.slice(2);
  }
  if (specifier.startsWith(".")) {
    const fromDir = path.dirname(fromRelPath);
    const resolvedRel = slash(path.normalize(path.join(fromDir, specifier)));
    if (resolvedRel.startsWith("features/")) {
      return resolvedRel;
    }
  }
  return null;
}

function isDeepCrossFeatureImport(fromRelPath: string, specifier: string): boolean {
  const target = resolveFeatureImportTarget(fromRelPath, specifier);
  if (!target) {
    return false;
  }
  const targetParts = target.split("/");
  const targetFeature = targetParts[1];
  if (!targetFeature || targetParts.length <= 2) {
    return false;
  }
  if (
    targetParts.length === 3 &&
    (targetParts[2] === "index" || targetParts[2] === "index.ts" || targetParts[2] === "index.tsx")
  ) {
    return false;
  }
  const fromParts = fromRelPath.split("/");
  if (fromParts[0] === "features" && fromParts[1] === targetFeature) {
    return false;
  }
  return true;
}

describe("frontend source boundaries", () => {
  const allProductionSourceFiles = walk(SRC);

  it("locks the shrinking legacy transport inventory", () => {
    expect(LEGACY_TRANSPORT_CONSUMERS.size).toBe(0);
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
      // Orval's generated transport adapter is the single approved non-feature boundary.
      if (relPath === "lib/bff-request.ts" || relPath === "lib/orval-fetch.ts") {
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
    const uiFiles = allProductionSourceFiles.filter((file) => relative(file).startsWith("components/ui/"));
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
    const libFiles = allProductionSourceFiles.filter((file) => relative(file).startsWith("lib/"));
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

  it("enforces feature barrel entry points (features/<feature>/index.ts) for imports outside a feature", () => {
    const featuresDir = path.join(SRC, "features");
    const featureFolders = fs
      .readdirSync(featuresDir, { withFileTypes: true })
      .filter((entry) => entry.isDirectory())
      .map((entry) => entry.name);

    for (const feature of featureFolders) {
      const barrelPath = path.join(featuresDir, feature, "index.ts");
      expect(fs.existsSync(barrelPath), `missing barrel entry point: features/${feature}/index.ts`).toBe(
        true,
      );
    }

    const violations: string[] = [];

    for (const absolutePath of allProductionSourceFiles) {
      const relPath = relative(absolutePath);
      const parsed = sourceFile(absolutePath);
      const specifiers = moduleSpecifiersFromSource(parsed);

      for (const spec of specifiers) {
        if (isDeepCrossFeatureImport(relPath, spec)) {
          violations.push(`${relPath} deep-imports ${spec}`);
        }
      }
    }

    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("keeps transaction routes free of Recharts imports through their module graph", () => {
    const entrypoints = [
      path.join(SRC, "app/(protected)/transactions/page.tsx"),
      path.join(SRC, "app/(protected)/transactions/new/page.tsx"),
    ];
    const visited = new Set<string>();
    const rechartsImporters: string[] = [];

    function resolveLocalImport(fromFile: string, specifier: string): string | null {
      let base: string | null = null;
      if (specifier.startsWith("@/")) {
        base = path.join(SRC, specifier.slice(2));
      } else if (specifier.startsWith(".")) {
        base = path.resolve(path.dirname(fromFile), specifier);
      }
      if (!base) return null;
      for (const candidate of [
        base,
        `${base}.ts`,
        `${base}.tsx`,
        path.join(base, "index.ts"),
        path.join(base, "index.tsx"),
      ]) {
        if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
          return candidate;
        }
      }
      return null;
    }

    function traverse(file: string) {
      if (visited.has(file)) return;
      visited.add(file);
      const parsed = sourceFile(file);
      for (const specifier of moduleSpecifiersFromSource(parsed)) {
        if (specifier === "recharts" || specifier.startsWith("recharts/")) {
          rechartsImporters.push(relative(file));
        }
        const resolved = resolveLocalImport(file, specifier);
        if (resolved) traverse(resolved);
      }
    }

    for (const entry of entrypoints) {
      traverse(entry);
    }

    expect(rechartsImporters).toEqual([]);
  });
});
