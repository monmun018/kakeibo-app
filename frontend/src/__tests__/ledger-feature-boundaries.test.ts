import fs from "node:fs";
import path from "node:path";
import * as ts from "typescript";
import { describe, expect, it } from "vitest";

const SRC = path.resolve(__dirname, "..");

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
    if (ext === ".ts" || ext === ".tsx") {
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

function resolveImportTarget(importingFileRel: string, specifier: string): string {
  const normalizedSpec = slash(specifier);
  if (normalizedSpec.startsWith(".")) {
    const importingDir = path.resolve(SRC, path.dirname(slash(importingFileRel)));
    const resolvedPath = path.resolve(importingDir, normalizedSpec);
    return slash(path.relative(SRC, resolvedPath));
  }
  if (normalizedSpec.startsWith("src/")) {
    return normalizedSpec.slice(4);
  }
  if (normalizedSpec.startsWith("@/")) {
    return normalizedSpec.slice(2);
  }
  return normalizedSpec;
}

function isFeatureDeepImport(feature: string, importingFileRel: string, specifier: string): boolean {
  const target = resolveImportTarget(importingFileRel, specifier);
  return target.startsWith(`features/${feature}/`);
}

function isAccountsDeepImport(importingFileRel: string, specifier: string): boolean {
  return isFeatureDeepImport("accounts", importingFileRel, specifier);
}

describe("ledger feature boundaries - accounts", () => {
  it("correctly resolves relative module specifiers and detects accounts deep imports", () => {
    expect(isAccountsDeepImport("features/transactions/example.ts", "../accounts/api")).toBe(true);
    expect(isAccountsDeepImport("app/(protected)/accounts/page.tsx", "../../../features/accounts")).toBe(
      false,
    );
    expect(isAccountsDeepImport("features/transactions/example.ts", "../accounts/model")).toBe(true);
  });

  it("enforces thin accounts page route assertions", () => {
    const pagePath = path.join(SRC, "app/(protected)/accounts/page.tsx");
    const content = fs.readFileSync(pagePath, "utf8");

    // Must not have "use client"
    expect(content).not.toContain('"use client"');
    expect(content).not.toContain("'use client'");

    // Must not contain React state/effect hooks
    expect(content).not.toMatch(/\b(useState|useEffect|useCallback|useMemo|useRef|useReducer)\b/);

    // Must not contain /api/bff, bffRequest, bffFetch, localizedBffFetch
    expect(content).not.toContain("/api/bff");
    expect(content).not.toMatch(/\bbffRequest\b/);
    expect(content).not.toMatch(/\bbffFetch\b/);
    expect(content).not.toMatch(/\blocalizedBffFetch\b/);

    // Must not contain DTO/request/mutation implementation
    expect(content).not.toMatch(/async\s+function\s+request/);
    expect(content).not.toMatch(/type\s+ApiListResponse/);
    expect(content).not.toMatch(/type\s+AccountType/);
    expect(content).not.toMatch(/type\s+Account\b/);

    // Page imports AccountsScreen from public features/accounts folder entrypoint and only renders it
    expect(content).toMatch(
      /import\s+\{\s*AccountsScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/accounts["']/,
    );
    expect(content).toMatch(
      /export\s+default\s+function\s+AccountsPage\(\)\s*\{\s*return\s*<AccountsScreen\s*\/>;?\s*\}/,
    );
  });

  it("enforces AccountsScreen boundary contracts", () => {
    const screenPath = path.join(SRC, "features/accounts/AccountsScreen.tsx");
    expect(fs.existsSync(screenPath)).toBe(true);

    const content = fs.readFileSync(screenPath, "utf8");

    // Is client-owned
    expect(content).toMatch(/^["']use client["']/);

    // Contains no bff-request / bff-fetch / localizedBffFetch
    expect(content).not.toMatch(/bff-request/);
    expect(content).not.toMatch(/bff-fetch/);
    expect(content).not.toMatch(/localizedBffFetch/);

    // Contains no local generic request<T>
    expect(content).not.toMatch(/request\s*</);

    // Contains no response Array.isArray / .data / items fallback
    expect(content).not.toMatch(/Array\.isArray/);
    expect(content).not.toMatch(/\.data\b/);
    expect(content).not.toMatch(/\.items\b/);
  });

  it("ensures accounts/api.ts is the only accounts feature file importing bff-request", () => {
    const accountsDir = path.join(SRC, "features/accounts");
    const files = walk(accountsDir);

    const bffRequestImporters: string[] = [];
    for (const file of files) {
      const relPath = relative(file);
      const content = fs.readFileSync(file, "utf8");
      if (/bff-request/.test(content)) {
        bffRequestImporters.push(relPath);
      }
    }

    expect(bffRequestImporters).toEqual(["features/accounts/api.ts"]);
  });

  it("prevents outside files from deep-importing features/accounts submodules", () => {
    const allFiles = walk(SRC);
    const deepImports: string[] = [];

    for (const file of allFiles) {
      const relPath = relative(file);
      if (relPath.startsWith("features/accounts/")) {
        continue; // internal to features/accounts is fine
      }

      const parsed = sourceFile(file);
      const specifiers = moduleSpecifiersFromSource(parsed);

      for (const spec of specifiers) {
        if (isAccountsDeepImport(relPath, spec)) {
          deepImports.push(`${relPath} imports ${spec}`);
        }
      }
    }

    expect(deepImports).toEqual([]);
  });
});

describe("ledger feature boundaries - categories", () => {
  it("correctly resolves relative module specifiers and detects categories deep imports", () => {
    expect(isFeatureDeepImport("categories", "features/transactions/example.ts", "../categories/api")).toBe(
      true,
    );
    expect(
      isFeatureDeepImport(
        "categories",
        "app/(protected)/categories/page.tsx",
        "../../../features/categories/model",
      ),
    ).toBe(true);
    expect(
      isFeatureDeepImport(
        "categories",
        "app/(protected)/categories/page.tsx",
        "../../../features/categories",
      ),
    ).toBe(false);
  });

  it("enforces thin categories page route assertions", () => {
    const pagePath = path.join(SRC, "app/(protected)/categories/page.tsx");
    const content = fs.readFileSync(pagePath, "utf8");

    // Must not have "use client"
    expect(content).not.toContain('"use client"');
    expect(content).not.toContain("'use client'");

    // Must not contain React state/effect hooks
    expect(content).not.toMatch(/\b(useState|useEffect|useCallback|useMemo|useRef|useReducer)\b/);

    // Must not contain /api/bff, bffRequest, bffFetch, localizedBffFetch
    expect(content).not.toContain("/api/bff");
    expect(content).not.toMatch(/\bbffRequest\b/);
    expect(content).not.toMatch(/\bbffFetch\b/);
    expect(content).not.toMatch(/\blocalizedBffFetch\b/);

    // Must not contain DTO/request/mutation implementation
    expect(content).not.toMatch(/async\s+function\s+request/);
    expect(content).not.toMatch(/type\s+ApiListResponse/);
    expect(content).not.toMatch(/type\s+CategoryType/);
    expect(content).not.toMatch(/type\s+Category\b/);

    // Page imports CategoriesScreen from public features/categories folder entrypoint and only renders it
    expect(content).toMatch(
      /import\s+\{\s*CategoriesScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/categories["']/,
    );
    expect(content).toMatch(
      /export\s+default\s+function\s+CategoriesPage\(\)\s*\{\s*return\s*<CategoriesScreen\s*\/>;?\s*\}/,
    );
  });

  it("enforces CategoriesScreen boundary contracts", () => {
    const screenPath = path.join(SRC, "features/categories/CategoriesScreen.tsx");
    expect(fs.existsSync(screenPath)).toBe(true);

    const content = fs.readFileSync(screenPath, "utf8");

    // Is client-owned
    expect(content).toMatch(/^["']use client["']/);

    // Contains no bff-request / bff-fetch / localizedBffFetch
    expect(content).not.toMatch(/bff-request/);
    expect(content).not.toMatch(/bff-fetch/);
    expect(content).not.toMatch(/localizedBffFetch/);

    // Contains no local generic request<T>
    expect(content).not.toMatch(/request\s*</);

    // Contains no response Array.isArray / .data / items fallback
    expect(content).not.toMatch(/Array\.isArray/);
    expect(content).not.toMatch(/\.data\b/);
    expect(content).not.toMatch(/\.items\b/);
  });

  it("ensures categories/api.ts is the only categories feature file importing bff-request", () => {
    const categoriesDir = path.join(SRC, "features/categories");
    const files = walk(categoriesDir);

    const bffRequestImporters: string[] = [];
    for (const file of files) {
      const relPath = relative(file);
      const content = fs.readFileSync(file, "utf8");
      if (/bff-request/.test(content)) {
        bffRequestImporters.push(relPath);
      }
    }

    expect(bffRequestImporters).toEqual(["features/categories/api.ts"]);
  });

  it("prevents outside files from deep-importing features/categories submodules", () => {
    const allFiles = walk(SRC);
    const deepImports: string[] = [];

    for (const file of allFiles) {
      const relPath = relative(file);
      if (relPath.startsWith("features/categories/")) {
        continue; // internal to features/categories is fine
      }

      const parsed = sourceFile(file);
      const specifiers = moduleSpecifiersFromSource(parsed);

      for (const spec of specifiers) {
        if (isFeatureDeepImport("categories", relPath, spec)) {
          deepImports.push(`${relPath} imports ${spec}`);
        }
      }
    }

    expect(deepImports).toEqual([]);
  });
});

describe("ledger feature boundaries - transaction form", () => {
  it("correctly resolves relative module specifiers and detects transactions deep imports", () => {
    expect(
      isFeatureDeepImport(
        "transactions",
        "app/(protected)/calendar/page.tsx",
        "../../../features/transactions/components/TransactionFormFields",
      ),
    ).toBe(true);
    expect(
      isFeatureDeepImport(
        "transactions",
        "app/(protected)/calendar/page.tsx",
        "../../../features/transactions/model",
      ),
    ).toBe(true);
    expect(
      isFeatureDeepImport(
        "transactions",
        "app/(protected)/calendar/page.tsx",
        "../../../features/transactions",
      ),
    ).toBe(false);
    expect(
      isFeatureDeepImport(
        "transactions",
        "app/(protected)/transactions/new/page.tsx",
        "../../../../features/transactions/api",
      ),
    ).toBe(true);
    expect(
      isFeatureDeepImport(
        "transactions",
        "app/(protected)/transactions/new/page.tsx",
        "../../../../features/transactions",
      ),
    ).toBe(false);
  });

  it("requires root transaction-form-fields.tsx to be absent and feature-owned replacement to exist", () => {
    const oldPath = path.join(SRC, "components/transaction-form-fields.tsx");
    const newPath = path.join(SRC, "features/transactions/components/TransactionFormFields.tsx");
    expect(fs.existsSync(oldPath)).toBe(false);
    expect(fs.existsSync(newPath)).toBe(true);
  });

  it("requires Calendar to import the transaction editor through public features/transactions entrypoint", () => {
    const calendarPath = path.join(SRC, "features/calendar/CalendarScreen.tsx");
    const content = fs.readFileSync(calendarPath, "utf8");
    expect(content).not.toMatch(/from\s+["'].*components\/transaction-form-fields["']/);
    expect(content).toMatch(
      /import\s+[\s\S]*?TransactionEditorForm[\s\S]*?\s+from\s+["']\.\.\/transactions["']/,
    );

    const editorPath = path.join(SRC, "features/transactions/components/TransactionEditorForm.tsx");
    const editorContent = fs.readFileSync(editorPath, "utf8");
    expect(editorContent).toMatch(
      /import\s+[\s\S]*?TransactionFormFields[\s\S]*?\s+from\s+["']\.\/TransactionFormFields["']/,
    );
  });

  it("requires rapid-capture transaction screen to import form component/contracts from internal TransactionFormFields module", () => {
    const rapidPath = path.join(SRC, "features/transactions/NewTransactionScreen.tsx");
    const content = fs.readFileSync(rapidPath, "utf8");
    expect(content).not.toMatch(/from\s+["']\.\/index["']/);
    expect(content).toMatch(
      /import\s+[\s\S]*?TransactionFormFields[\s\S]*?\s+from\s+["']\.\/components\/TransactionFormFields["']/,
    );
  });

  it("prevents outside files from deep-importing features/transactions submodules", () => {
    const allFiles = walk(SRC);
    const deepImports: string[] = [];

    for (const file of allFiles) {
      const relPath = relative(file);
      if (relPath.startsWith("features/transactions/")) {
        continue; // internal to features/transactions is fine
      }

      const parsed = sourceFile(file);
      const specifiers = moduleSpecifiersFromSource(parsed);

      for (const spec of specifiers) {
        if (isFeatureDeepImport("transactions", relPath, spec)) {
          deepImports.push(`${relPath} imports ${spec}`);
        }
      }
    }

    expect(deepImports).toEqual([]);
  });
});

describe("ledger feature boundaries - transactions screens", () => {
  it("enforces thin transactions list page route assertions", () => {
    const pagePath = path.join(SRC, "app/(protected)/transactions/page.tsx");
    const content = fs.readFileSync(pagePath, "utf8");

    expect(content).not.toContain('"use client"');
    expect(content).not.toContain("'use client'");
    expect(content).not.toMatch(/\b(useState|useEffect|useCallback|useMemo|useRef|useReducer)\b/);
    expect(content).not.toContain("/api/bff");
    expect(content).not.toMatch(/\bbffRequest\b/);
    expect(content).not.toMatch(/\bbffFetch\b/);
    expect(content).not.toMatch(/\blocalizedBffFetch\b/);
    expect(content).not.toMatch(/async\s+function\s+request/);

    expect(content).toMatch(
      /import\s+\{[^}]*TransactionsScreen[^}]*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/features\/transactions["']/,
    );
    expect(content).toMatch(
      /export\s+default\s+function\s+TransactionsPage\(\)\s*\{[\s\S]*?<TransactionsScreen\s*\/>[\s\S]*?\}/,
    );
  });

  it("enforces thin rapid-capture new transaction page route assertions", () => {
    const pagePath = path.join(SRC, "app/(protected)/transactions/new/page.tsx");
    const content = fs.readFileSync(pagePath, "utf8");

    expect(content).not.toContain('"use client"');
    expect(content).not.toContain("'use client'");
    expect(content).not.toMatch(/\b(useState|useEffect|useCallback|useMemo|useRef|useReducer)\b/);
    expect(content).not.toContain("/api/bff");
    expect(content).not.toMatch(/\bbffRequest\b/);
    expect(content).not.toMatch(/\bbffFetch\b/);
    expect(content).not.toMatch(/\blocalizedBffFetch\b/);
    expect(content).not.toMatch(/async\s+function\s+request/);

    expect(content).toMatch(
      /import\s+\{\s*NewTransactionScreen\s*\}\s+from\s+["']\.\.\/\.\.\/\.\.\/\.\.\/features\/transactions["']/,
    );
    expect(content).toMatch(
      /export\s+default\s+function\s+NewTransactionPage\(\)\s*\{\s*return\s*<NewTransactionScreen\s*\/>;?\s*\}/,
    );
  });

  it("enforces TransactionsScreen boundary contracts", () => {
    const screenPath = path.join(SRC, "features/transactions/TransactionsScreen.tsx");
    expect(fs.existsSync(screenPath)).toBe(true);

    const content = fs.readFileSync(screenPath, "utf8");

    expect(content).toMatch(/^["']use client["']/);
    expect(content).not.toMatch(/bff-request/);
    expect(content).not.toMatch(/bff-fetch/);
    expect(content).not.toMatch(/localizedBffFetch/);
    expect(content).not.toMatch(/request\s*</);
    expect(content).not.toMatch(/Array\.isArray/);
    expect(content).not.toMatch(/\.data\b/);
  });

  it("enforces NewTransactionScreen boundary contracts", () => {
    const screenPath = path.join(SRC, "features/transactions/NewTransactionScreen.tsx");
    expect(fs.existsSync(screenPath)).toBe(true);

    const content = fs.readFileSync(screenPath, "utf8");

    expect(content).toMatch(/^["']use client["']/);
    expect(content).not.toMatch(/bff-request/);
    expect(content).not.toMatch(/bff-fetch/);
    expect(content).not.toMatch(/localizedBffFetch/);
    expect(content).not.toMatch(/request\s*</);
    expect(content).not.toMatch(/Array\.isArray/);
    expect(content).not.toMatch(/\.data\b/);
  });

  it("requires root transactions-filter.tsx to be absent and feature-owned replacement to exist", () => {
    const oldPath = path.join(SRC, "components/transactions-filter.tsx");
    const newPath = path.join(SRC, "features/transactions/components/TransactionsFilter.tsx");
    expect(fs.existsSync(oldPath)).toBe(false);
    expect(fs.existsSync(newPath)).toBe(true);
  });

  it("ensures transactions/api.ts is the only transactions feature file importing bff-request", () => {
    const transactionsDir = path.join(SRC, "features/transactions");
    const files = walk(transactionsDir);

    const bffRequestImporters: string[] = [];
    for (const file of files) {
      const relPath = relative(file);
      const content = fs.readFileSync(file, "utf8");
      if (/bff-request/.test(content)) {
        bffRequestImporters.push(relPath);
      }
    }

    expect(bffRequestImporters).toEqual(["features/transactions/api.ts"]);
  });

  it("enforces zero useEffect usage across all frontend source files", () => {
    const files = walk(SRC);
    const filesUsingUseEffect: string[] = [];

    for (const file of files) {
      const content = fs.readFileSync(file, "utf8");
      if (/\buseEffect\b/.test(content)) {
        filesUsingUseEffect.push(relative(file));
      }
    }

    expect(filesUsingUseEffect).toEqual([]);
  });
});
