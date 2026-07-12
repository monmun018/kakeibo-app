import fs from "node:fs";
import path from "node:path";
import ts from "typescript";
import { describe, expect, it } from "vitest";

const SRC = path.resolve(__dirname, "..");
const FRONTEND_ROOT = path.resolve(SRC, "..");
const REPOSITORY_ROOT = path.resolve(FRONTEND_ROOT, "..");
const SOURCE_EXTENSIONS = [".ts", ".tsx", ".js", ".jsx"];

function walk(directory: string): string[] {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const absolute = path.join(directory, entry.name);
    return entry.isDirectory() ? walk(absolute) : SOURCE_EXTENSIONS.includes(path.extname(entry.name)) ? [absolute] : [];
  });
}

function isAllowedServerOrTest(file: string): boolean {
  const relative = path.relative(SRC, file).split(path.sep).join("/");
  return relative.startsWith("auth/") || relative.startsWith("backend/") || relative.startsWith("__tests__/") ||
    /(^|\/)route\.[jt]sx?$/.test(relative) || /(^|\/)(__tests__|test|tests)(\/|\.|$)/.test(relative);
}

function resolveImport(from: string, specifier: string): string | undefined {
  const base = specifier.startsWith("@/") ? path.join(SRC, specifier.slice(2)) : path.resolve(path.dirname(from), specifier);
  for (const candidate of [base, ...SOURCE_EXTENSIONS.map((extension) => base + extension), ...SOURCE_EXTENSIONS.map((extension) => path.join(base, `index${extension}`))]) {
    if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) return candidate;
  }
}

function browserModuleClosure(files: string[]): string[] {
  const queue = files.filter((file) => /^\s*["']use client["'];?/m.test(fs.readFileSync(file, "utf8")));
  const visited = new Set<string>();
  while (queue.length) {
    const file = queue.pop()!;
    if (visited.has(file) || isAllowedServerOrTest(file)) continue;
    visited.add(file);
    const source = fs.readFileSync(file, "utf8");
    const imports = Array.from(source.matchAll(/(?:import|export)\s+(?:[\s\S]*?\s+from\s+)?["']([^"']+)["']/g));
    for (const match of imports) {
      const dependency = resolveImport(file, match[1]);
      if (dependency && dependency.startsWith(SRC)) queue.push(dependency);
    }
  }
  return Array.from(visited).sort();
}

describe("browser authentication source audit", () => {
  const allSource = walk(SRC);
  const browserModules = browserModuleClosure(allSource);

  it("keeps tokens, refresh machinery, and authorization headers out of the browser graph", () => {
    const forbiddenNames = new Set(["accessToken", "refreshToken", "getAccessToken", "refreshAuth", "authHeaders", "Authorization"]);
    const violations = browserModules.flatMap((file) => {
      const source = fs.readFileSync(file, "utf8");
      const sourceFile = ts.createSourceFile(file, source, ts.ScriptTarget.Latest, true, file.endsWith("x") ? ts.ScriptKind.TSX : ts.ScriptKind.TS);
      const findings: string[] = [];
      function report(node: ts.Node) {
        const line = sourceFile.getLineAndCharacterOfPosition(node.getStart()).line + 1;
        findings.push(`${path.relative(REPOSITORY_ROOT, file)}:${line}: ${node.getText(sourceFile)}`);
      }
      function visit(node: ts.Node) {
        if (ts.isIdentifier(node) && forbiddenNames.has(node.text)) {
          const harmlessLabel = ts.isPropertyAssignment(node.parent) && node.parent.name === node && ts.isStringLiteralLike(node.parent.initializer);
          if (!harmlessLabel) report(node);
        }
        if (ts.isStringLiteralLike(node) && (/auth-client/i.test(node.text) || /Bearer\s/i.test(node.text))) report(node);
        ts.forEachChild(node, visit);
      }
      visit(sourceFile);
      const credentialStorage = /(?:localStorage|sessionStorage)\s*\.\s*(?:getItem|setItem|removeItem)\s*\(\s*["'`](?:accessToken|refreshToken|auth|token)|(?:window|globalThis)\s*\.\s*(?:accessToken|refreshToken|authHeaders)/i;
      if (credentialStorage.test(source)) findings.push(`${path.relative(REPOSITORY_ROOT, file)}: credential storage/global`);
      return findings;
    });
    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("does not return token-shaped JSON from browser handlers", () => {
    const tokenJson = /(?:json|JSON\.stringify)\s*\([^\n]*(?:accessToken|refreshToken)/i;
    const violations = browserModules.filter((file) => tokenJson.test(fs.readFileSync(file, "utf8"))).map((file) => path.relative(REPOSITORY_ROOT, file));
    expect(violations, violations.join("\n")).toEqual([]);
  });

  it("never exposes auth secrets through NEXT_PUBLIC variables or image build arguments", () => {
    const infrastructureFiles = [path.join(FRONTEND_ROOT, "Dockerfile"), path.join(REPOSITORY_ROOT, "docker-compose.yml"), path.join(REPOSITORY_ROOT, "docker-compose.prod.yml")];
    expect(infrastructureFiles.every(fs.existsSync), infrastructureFiles.join("\n")).toBe(true);
    const files = [...infrastructureFiles, ...allSource];
    const secretPattern = /NEXT_PUBLIC_[A-Z0-9_]*(?:SECRET|TOKEN|SESSION|REDIS|INTERNAL|BFF)/;
    const violations = files.flatMap((file) => fs.readFileSync(file, "utf8").split("\n").flatMap((line, index) => secretPattern.test(line) ? [`${path.relative(REPOSITORY_ROOT, file)}:${index + 1}: ${line.trim()}`] : []));
    expect(violations, violations.join("\n")).toEqual([]);
  });
});
