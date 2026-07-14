const POLICY: Readonly<Record<string, ReadonlySet<string>>> = {
  accounts: new Set(["GET", "POST", "PATCH"]),
  budgets: new Set(["GET", "POST", "PATCH"]),
  categories: new Set(["GET", "POST", "PATCH"]),
  drafts: new Set(["GET", "POST", "PATCH"]),
  receipts: new Set(["GET", "POST", "PATCH"]),
  reports: new Set(["GET"]),
  tools: new Set(["GET", "POST", "PATCH"]),
  transactions: new Set(["GET", "POST", "PATCH"]),
  users: new Set(["GET", "POST", "PATCH"]),
};

export function normalizePath(path: readonly string[]): string[] | null {
  if (path.length === 0) return null;
  const normalized: string[] = [];
  for (const rawSegment of path) {
    let segment: string;
    try {
      segment = decodeURIComponent(rawSegment);
    } catch {
      return null;
    }
    if (
      !segment ||
      segment === "." ||
      segment === ".." ||
      segment.includes("/") ||
      segment.includes("\\") ||
      segment.includes("\0")
    ) {
      return null;
    }
    normalized.push(segment);
  }
  return normalized;
}

export function isAllowed(method: string, path: readonly string[]): boolean {
  const normalized = normalizePath(path);
  if (!normalized) return false;
  return POLICY[normalized[0]]?.has(method.toUpperCase()) ?? false;
}
