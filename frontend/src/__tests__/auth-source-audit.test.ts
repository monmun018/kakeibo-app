import fs from "node:fs";
import path from "node:path";
import * as ts from "typescript";
import { describe, expect, it } from "vitest";

const SRC = path.resolve(__dirname, "..");
const FRONTEND_ROOT = path.resolve(SRC, "..");
const REPOSITORY_ROOT = path.resolve(FRONTEND_ROOT, "..");
const REFRESH_TOKEN_ENTITY = path.join(
  REPOSITORY_ROOT,
  "backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/RefreshTokenEntity.java",
);
const REFRESH_TOKEN_REPOSITORY = path.join(
  REPOSITORY_ROOT,
  "backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/RefreshTokenJpaRepository.java",
);
const REFRESH_TOKEN_MIGRATION = path.join(
  REPOSITORY_ROOT,
  "backend/src/main/resources/db/migration/V29__add_refresh_token_families.sql",
);
const SOURCE_EXTENSIONS = new Set([".ts", ".tsx", ".js", ".jsx"]);
const TOKEN_IDENTIFIERS = new Set([
  "accessToken",
  "refreshToken",
  "getAccessToken",
  "refreshAuth",
  "authHeaders",
  "Authorization",
]);
const TOKEN_SERVER_MODULES = new Set([
  "app/api/auth/shared.ts",
  "auth/auth-types.ts",
  "auth/memory-session-store.ts",
  "auth/redis-session-store.ts",
  "auth/refresh-coordinator.ts",
  "auth/session-service.ts",
  "auth/session-store.ts",
  "auth/token-service.ts",
  "backend/api-client.ts",
]);
function isTokenIdentifier(value: string): boolean {
  return TOKEN_IDENTIFIERS.has(value) || /^(?:accessToken|refreshToken)(?:ExpiresAt)?$/.test(value);
}

function slash(value: string): string {
  return value.split(path.sep).join("/");
}
function relative(file: string): string {
  return slash(path.relative(SRC, file));
}
function walk(directory: string): string[] {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const absolute = path.join(directory, entry.name);
    return entry.isDirectory()
      ? walk(absolute)
      : SOURCE_EXTENSIONS.has(path.extname(entry.name))
        ? [absolute]
        : [];
  });
}
function isTest(file: string): boolean {
  return /(^|\/)(__tests__|tests?)(\/|\.|$)/.test(relative(file));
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
function hasUseClient(file: string): boolean {
  const statements = sourceFile(file).statements;
  return statements.some(
    (statement) =>
      ts.isExpressionStatement(statement) &&
      ts.isStringLiteral(statement.expression) &&
      statement.expression.text === "use client",
  );
}
function moduleSpecifiers(file: string): string[] {
  return moduleSpecifiersFromSource(sourceFile(file));
}
function moduleSpecifiersFromSource(parsed: ts.SourceFile): string[] {
  const found: string[] = [];
  function visit(node: ts.Node) {
    if (
      (ts.isImportDeclaration(node) || ts.isExportDeclaration(node)) &&
      node.moduleSpecifier &&
      ts.isStringLiteral(node.moduleSpecifier)
    )
      found.push(node.moduleSpecifier.text);
    if (ts.isCallExpression(node) && node.arguments.length === 1 && ts.isStringLiteral(node.arguments[0])) {
      if (
        node.expression.kind === ts.SyntaxKind.ImportKeyword ||
        (ts.isIdentifier(node.expression) && node.expression.text === "require")
      )
        found.push(node.arguments[0].text);
    }
    ts.forEachChild(node, visit);
  }
  visit(parsed);
  return found;
}
function resolveImport(from: string, specifier: string): string | undefined {
  const resolved = ts.resolveModuleName(
    specifier,
    from,
    {
      baseUrl: FRONTEND_ROOT,
      paths: { "@/*": ["src/*"] },
      moduleResolution: ts.ModuleResolutionKind.Bundler,
      allowJs: true,
      jsx: ts.JsxEmit.Preserve,
    },
    ts.sys,
  ).resolvedModule?.resolvedFileName;
  return resolved && resolved.startsWith(SRC) ? resolved : undefined;
}
function isServerBoundary(file: string): boolean {
  return (
    /(^|\/)route\.[jt]sx?$/.test(relative(file)) ||
    TOKEN_SERVER_MODULES.has(relative(file)) ||
    sourceFile(file).statements.some(
      (statement) =>
        ts.isImportDeclaration(statement) &&
        ts.isStringLiteral(statement.moduleSpecifier) &&
        statement.moduleSpecifier.text === "server-only",
    )
  );
}
function browserClosure(files: string[]): { modules: string[]; boundaryViolations: string[] } {
  const queue = files.filter((file) => !isTest(file) && hasUseClient(file));
  const visited = new Set<string>();
  const boundaryViolations = new Set<string>();
  while (queue.length) {
    const file = queue.pop()!;
    if (visited.has(file)) continue;
    visited.add(file);
    for (const specifier of moduleSpecifiers(file)) {
      const dependency = resolveImport(file, specifier);
      if (!dependency || isTest(dependency)) continue;
      if (isServerBoundary(dependency))
        boundaryViolations.add(`${relative(file)} -> ${relative(dependency)}`);
      else queue.push(dependency);
    }
  }
  return { modules: Array.from(visited).sort(), boundaryViolations: Array.from(boundaryViolations).sort() };
}

function tokenExpression(
  node: ts.Node,
  declarations: Map<string, ts.Expression>,
  seen = new Set<string>(),
): boolean {
  if (ts.isIdentifier(node)) {
    if (isTokenIdentifier(node.text) || /^tokenSet$/i.test(node.text)) return true;
    const initializer = declarations.get(node.text);
    if (initializer && !seen.has(node.text)) {
      seen.add(node.text);
      return tokenExpression(initializer, declarations, seen);
    }
  }
  if (ts.isPropertyAccessExpression(node) && /^(?:accessToken|refreshToken)$/i.test(node.name.text))
    return true;
  if (
    ts.isElementAccessExpression(node) &&
    /^(?:accessToken|refreshToken)$/i.test(node.argumentExpression.getText().replace(/["']/g, ""))
  )
    return true;
  let found = false;
  ts.forEachChild(node, (child) => {
    if (!found && tokenExpression(child, declarations, seen)) found = true;
  });
  return found;
}
export function publicTokenResponseViolations(source: string, name = "fixture.ts"): string[] {
  const parsed = sourceFile(name, source);
  const declarations = new Map<string, ts.Expression>();
  function collect(node: ts.Node) {
    if (ts.isVariableDeclaration(node) && ts.isIdentifier(node.name) && node.initializer)
      declarations.set(node.name.text, node.initializer);
    ts.forEachChild(node, collect);
  }
  collect(parsed);
  const violations: string[] = [];
  function visit(node: ts.Node) {
    if (ts.isCallExpression(node)) {
      const callee = node.expression.getText(parsed);
      const publicJson = /^(?:NextResponse|Response)\.json$/.test(callee) || callee === "privateJson";
      if (publicJson && node.arguments[0] && tokenExpression(node.arguments[0], declarations))
        violations.push(`${name}:${parsed.getLineAndCharacterOfPosition(node.getStart()).line + 1}`);
    }
    if (
      ts.isNewExpression(node) &&
      node.expression.getText(parsed) === "Response" &&
      node.arguments?.[0] &&
      tokenExpression(node.arguments[0], declarations)
    ) {
      violations.push(`${name}:${parsed.getLineAndCharacterOfPosition(node.getStart()).line + 1}`);
    }
    ts.forEachChild(node, visit);
  }
  visit(parsed);
  return violations;
}

export function sensitiveDockerDirectives(source: string): string[] {
  const logical = source.replace(/\\\r?\n\s*/g, " ").split(/\r?\n/);
  const sensitive =
    /^(?:BFF_SHARED_SECRET|REDIS_URL|REDIS_PASSWORD|SESSION_[A-Z0-9_]*|[A-Z0-9_]*(?:SECRET|TOKEN)[A-Z0-9_]*)$/i;
  return logical.flatMap((raw, index) => {
    const line = raw.trim();
    const match = /^(ARG|ENV)\s+(.+)$/i.exec(line);
    if (!match) return [];
    const rest = match[2].trim();
    const keys =
      match[1].toUpperCase() === "ARG"
        ? [rest.split(/[=\s]/, 1)[0]]
        : rest.includes("=")
          ? Array.from(rest.matchAll(/(?:^|\s)([A-Za-z_][A-Za-z0-9_]*)=/g), (item) => item[1])
          : [rest.split(/\s+/, 1)[0]];
    return keys.some((key) => sensitive.test(key)) ? [`Dockerfile:${index + 1}: ${line}`] : [];
  });
}

function productionTokenViolations(files: string[]): string[] {
  return files
    .filter((file) => !isTest(file))
    .flatMap((file) => {
      const rel = relative(file);
      const route = /(^|\/)route\.[jt]sx?$/.test(rel);
      const allowed = route || TOKEN_SERVER_MODULES.has(rel);
      const parsed = sourceFile(file);
      const findings: string[] = [];
      function visit(node: ts.Node) {
        if (ts.isIdentifier(node) && isTokenIdentifier(node.text)) {
          const harmlessLabel =
            ts.isPropertyAssignment(node.parent) &&
            node.parent.name === node &&
            ts.isStringLiteralLike(node.parent.initializer);
          if (!harmlessLabel && !allowed)
            findings.push(
              `${rel}:${parsed.getLineAndCharacterOfPosition(node.getStart()).line + 1}:${node.text}`,
            );
        }
        ts.forEachChild(node, visit);
      }
      visit(parsed);
      if (allowed && !route && findings.length === 0 && !isServerBoundary(file))
        findings.push(`${rel}:missing server-only boundary`);
      return findings;
    });
}
function browserTransportViolations(files: string[]): string[] {
  const forbidden =
    /auth-client|Bearer\s|(?:localStorage|sessionStorage)\s*\.\s*(?:getItem|setItem|removeItem)\s*\(\s*["'`](?:accessToken|refreshToken|auth|token)|(?:window|globalThis)\s*\.\s*(?:accessToken|refreshToken|authHeaders)/i;
  return files.flatMap((file) =>
    fs
      .readFileSync(file, "utf8")
      .split("\n")
      .flatMap((line, index) =>
        forbidden.test(line) ? [`${relative(file)}:${index + 1}:${line.trim()}`] : [],
      ),
  );
}

describe("browser authentication source audit", () => {
  const allSource = walk(SRC);
  const browser = browserClosure(allSource);

  it("resolves multiline static, alias, literal dynamic-import, and require dependencies", () => {
    const fixture = path.join(SRC, "components", "fixture.ts");
    const parsed = sourceFile(
      fixture,
      `import {\n x\n} from "@/auth/token-service"; export * from "../lib/bff-fetch"; import("../backend/api-client"); require("../auth/session-service");`,
    );
    expect(parsed.statements.length).toBeGreaterThan(0);
    expect(moduleSpecifiersFromSource(parsed)).toEqual([
      "@/auth/token-service",
      "../lib/bff-fetch",
      "../backend/api-client",
      "../auth/session-service",
    ]);
  });

  it("never crosses from a client dependency graph into a server boundary", () => {
    expect(browser.boundaryViolations, browser.boundaryViolations.join("\n")).toEqual([]);
  });

  it("keeps token identifiers and browser authorization machinery out of the client graph", () => {
    const violations = [
      ...productionTokenViolations(browser.modules),
      ...browserTransportViolations(browser.modules),
    ];
    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("detects unsafe public token JSON while allowing an authenticated boolean", () => {
    expect(publicTokenResponseViolations(`return NextResponse.json({ accessToken });`)).not.toEqual([]);
    expect(
      publicTokenResponseViolations(`const tokenSet = upstream; return Response.json(tokenSet);`),
    ).not.toEqual([]);
    expect(
      publicTokenResponseViolations(`return new Response(JSON.stringify({ refreshToken }));`),
    ).not.toEqual([]);
    expect(publicTokenResponseViolations(`return NextResponse.json({ authenticated: true });`)).toEqual([]);
  });

  it("does not expose tokens from any public Route Handler response", () => {
    const responseFiles = allSource.filter(
      (file) => /app\/.*\/route\.ts$/.test(slash(file)) || relative(file) === "app/api/auth/shared.ts",
    );
    const violations = responseFiles.flatMap((file) =>
      publicTokenResponseViolations(fs.readFileSync(file, "utf8"), relative(file)),
    );
    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("rejects secret ARG and both ENV syntaxes while permitting the Google client id", () => {
    expect(sensitiveDockerDirectives("ARG BFF_SHARED_SECRET")).not.toEqual([]);
    expect(sensitiveDockerDirectives("ENV REDIS_URL=redis://secret SESSION_STORE_DRIVER=redis")).not.toEqual(
      [],
    );
    expect(sensitiveDockerDirectives("ENV REDIS_PASSWORD hunter2")).not.toEqual([]);
    expect(
      sensitiveDockerDirectives("ARG NEXT_PUBLIC_GOOGLE_CLIENT_ID\nENV NEXT_PUBLIC_GOOGLE_CLIENT_ID=value"),
    ).toEqual([]);
  });

  it("keeps secrets out of Docker build layers and NEXT_PUBLIC variables", () => {
    const infrastructureFiles = [
      path.join(FRONTEND_ROOT, "Dockerfile"),
      path.join(REPOSITORY_ROOT, "docker-compose.yml"),
      path.join(REPOSITORY_ROOT, "docker-compose.prod.yml"),
    ];
    expect(infrastructureFiles.every(fs.existsSync), infrastructureFiles.join("\n")).toBe(true);
    const dockerViolations = sensitiveDockerDirectives(fs.readFileSync(infrastructureFiles[0], "utf8"));
    const publicSecret = /NEXT_PUBLIC_[A-Z0-9_]*(?:SECRET|TOKEN|SESSION|REDIS|INTERNAL|BFF)/;
    const publicViolations = [...infrastructureFiles, ...allSource].flatMap((file) =>
      fs
        .readFileSync(file, "utf8")
        .split("\n")
        .flatMap((line, index) =>
          publicSecret.test(line) ? [`${slash(path.relative(REPOSITORY_ROOT, file))}:${index + 1}`] : [],
        ),
    );
    expect(
      [...dockerViolations, ...publicViolations],
      [...dockerViolations, ...publicViolations].join("\n"),
    ).toEqual([]);
  });

  it("confines production token identifiers to enumerated server-only modules and Route Handlers", () => {
    const violations = productionTokenViolations(allSource);
    expect(violations, violations.join("\n")).toEqual([]);
    for (const module of Array.from(TOKEN_SERVER_MODULES))
      expect(fs.existsSync(path.join(SRC, module)), module).toBe(true);
  });

  it("stores and looks up refresh grants only by domain-separated hash", () => {
    const entity = fs.readFileSync(REFRESH_TOKEN_ENTITY, "utf8");
    const repository = fs.readFileSync(REFRESH_TOKEN_REPOSITORY, "utf8");
    const migration = fs.readFileSync(REFRESH_TOKEN_MIGRATION, "utf8");

    expect(entity).toContain('name = "token_hash"');
    expect(entity).not.toMatch(/private String token;/);
    expect(repository).toContain("findByTokenHash");
    expect(repository).not.toMatch(/findByToken\s*\(/);
    expect(migration).toContain("'refresh-token:v1:' || legacy.token");
    expect(migration).toMatch(/DROP COLUMN token/i);
  });
});
