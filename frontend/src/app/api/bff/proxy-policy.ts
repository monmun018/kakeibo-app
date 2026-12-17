const SAFE_SEGMENT = /^[A-Za-z0-9_-]+$/;

type Method = "GET" | "HEAD" | "POST" | "PATCH";

function safePath(path: readonly string[]): boolean {
  return (
    path.length > 0 &&
    path.every((segment) => SAFE_SEGMENT.test(segment) && segment !== "." && segment !== "..")
  );
}

const isId = (value: string | undefined): boolean => Boolean(value && SAFE_SEGMENT.test(value));
const exact = (path: readonly string[], ...expected: string[]): boolean =>
  path.length === expected.length && expected.every((value, index) => path[index] === value);

export function isAllowed(method: string, path: readonly string[]): boolean {
  if (!safePath(path)) return false;
  const normalizedMethod = method.toUpperCase() as Method;

  if (exact(path, "accounts")) return normalizedMethod === "GET" || normalizedMethod === "POST";
  if (path[0] === "accounts" && path.length === 2 && isId(path[1])) return normalizedMethod === "PATCH";
  if (
    path[0] === "accounts" &&
    path.length === 3 &&
    isId(path[1]) &&
    ["archive", "unarchive", "delete"].includes(path[2])
  )
    return normalizedMethod === "POST";
  if (path[0] === "accounts" && path.length === 3 && isId(path[1]) && path[2] === "deletion-preview")
    return normalizedMethod === "GET";
  if (path[0] === "accounts" && path[1] === "deletion-operations" && path.length === 3 && isId(path[2]))
    return normalizedMethod === "GET";

  if (exact(path, "budgets")) return normalizedMethod === "GET" || normalizedMethod === "POST";

  if (exact(path, "categories")) return normalizedMethod === "GET" || normalizedMethod === "POST";
  if (path[0] === "categories" && path.length === 2 && isId(path[1])) return normalizedMethod === "PATCH";
  if (path[0] === "categories" && path.length === 3 && isId(path[1]) && path[2] === "delete")
    return normalizedMethod === "POST";

  if (exact(path, "transactions")) return normalizedMethod === "GET" || normalizedMethod === "POST";
  if (path[0] === "transactions" && path.length === 2 && isId(path[1]))
    return normalizedMethod === "GET" || normalizedMethod === "PATCH";
  if (path[0] === "transactions" && path.length === 3 && isId(path[1]) && path[2] === "delete")
    return normalizedMethod === "POST";
  if (
    exact(path, "transactions", "import", "pdf", "preview") ||
    exact(path, "transactions", "import", "pdf", "commit")
  )
    return normalizedMethod === "POST";
  if (exact(path, "transactions", "import", "pdf", "history")) return normalizedMethod === "GET";
  if (
    path.length === 5 &&
    exact(path.slice(0, 4), "transactions", "import", "pdf", "history") &&
    isId(path[4])
  )
    return normalizedMethod === "GET";

  if (
    path[0] === "reports" &&
    path.length === 2 &&
    ["monthly-summary", "calendar-month", "calendar-day", "net-worth", "cashflow-range"].includes(path[1])
  )
    return normalizedMethod === "GET";

  if (exact(path, "users", "me")) return normalizedMethod === "GET" || normalizedMethod === "PATCH";
  if (exact(path, "users", "me", "password")) return normalizedMethod === "POST";
  if (exact(path, "users", "me", "sessions")) return normalizedMethod === "GET";
  if (
    path[0] === "users" &&
    path[1] === "me" &&
    path[2] === "sessions" &&
    path.length === 5 &&
    isId(path[3]) &&
    path[4] === "revoke"
  )
    return normalizedMethod === "POST";
  if (exact(path, "users", "me", "sessions", "revoke-all")) return normalizedMethod === "POST";

  if (exact(path, "receipts")) return normalizedMethod === "GET";
  if (exact(path, "receipts", "capabilities")) return normalizedMethod === "GET";
  if (exact(path, "receipts", "upload-manifest")) return normalizedMethod === "POST";
  if (exact(path, "receipts", "uploads", "register")) return normalizedMethod === "POST";
  if (path[0] === "receipts" && path.length === 2 && isId(path[1])) return normalizedMethod === "GET";
  if (path[0] === "receipts" && path.length === 3 && isId(path[1])) {
    if (path[2] === "draft") return normalizedMethod === "GET" || normalizedMethod === "PATCH";
    if (["binary", "retry", "confirm", "cancel"].includes(path[2])) return normalizedMethod === "POST";
    if (path[2] === "preview") return normalizedMethod === "GET";
  }
  if (
    path[0] === "receipts" &&
    path.length === 4 &&
    isId(path[1]) &&
    path[2] === "preview" &&
    path[3] === "content"
  )
    return normalizedMethod === "GET";
  if (
    path[0] === "receipts" &&
    path.length === 5 &&
    isId(path[1]) &&
    path[2] === "assets" &&
    isId(path[3]) &&
    (path[4] === "complete" || path[4] === "binary")
  )
    return normalizedMethod === "POST";

  if (path[0] === "drafts" && path.length === 2 && isId(path[1])) return normalizedMethod === "PATCH";
  if (path[0] === "drafts" && path.length === 3 && isId(path[1]) && path[2] === "confirm")
    return normalizedMethod === "POST";

  if (exact(path, "mail-import", "connection"))
    return normalizedMethod === "GET" || normalizedMethod === "POST";
  if (exact(path, "mail-import", "connection", "default-account")) return normalizedMethod === "PATCH";
  if (
    path[0] === "mail-import" &&
    path[1] === "connection" &&
    path.length === 3 &&
    ["setup-complete", "rotate"].includes(path[2])
  )
    return normalizedMethod === "POST";
  if (exact(path, "mail-import", "connection", "verification", "check")) return normalizedMethod === "POST";
  if (exact(path, "mail-import", "runs")) return normalizedMethod === "GET" || normalizedMethod === "POST";
  if (path[0] === "mail-import" && path[1] === "runs" && path.length === 3 && isId(path[2]))
    return normalizedMethod === "GET";
  if (exact(path, "mail-import", "candidates")) return normalizedMethod === "GET";
  if (
    path[0] === "mail-import" &&
    path[1] === "candidates" &&
    path.length === 3 &&
    ["bulk-confirm", "bulk-defer", "bulk-discard", "ai-suggest-categories"].includes(path[2])
  )
    return normalizedMethod === "POST";
  if (path[0] === "mail-import" && path[1] === "candidates" && path.length === 3 && isId(path[2]))
    return normalizedMethod === "GET" || normalizedMethod === "PATCH";
  if (
    path[0] === "mail-import" &&
    path[1] === "candidates" &&
    path.length === 4 &&
    isId(path[2]) &&
    ["confirm", "defer", "discard", "reopen"].includes(path[3])
  )
    return normalizedMethod === "POST";

  if (exact(path, "export", "transactions")) return normalizedMethod === "POST";
  if (exact(path, "export", "backup")) return normalizedMethod === "POST";
  if (exact(path, "export", "jobs")) return normalizedMethod === "GET";
  if (path[0] === "export" && path[1] === "jobs" && path.length === 3 && isId(path[2]))
    return normalizedMethod === "GET";
  if (
    path[0] === "export" &&
    path[1] === "jobs" &&
    path.length === 4 &&
    isId(path[2]) &&
    path[3] === "download"
  )
    return normalizedMethod === "GET" || normalizedMethod === "HEAD";

  if (exact(path, "import", "csv", "presets")) return normalizedMethod === "GET";
  if (exact(path, "import", "csv", "upload")) return normalizedMethod === "POST";
  if (
    path[0] === "import" &&
    path[1] === "csv" &&
    path[2] === "sessions" &&
    path.length === 4 &&
    isId(path[3])
  )
    return normalizedMethod === "GET" || normalizedMethod === "PATCH";
  if (
    path[0] === "import" &&
    path[1] === "csv" &&
    path[2] === "sessions" &&
    path.length === 5 &&
    isId(path[3]) &&
    path[4] === "commit"
  )
    return normalizedMethod === "POST";
  if (
    path[0] === "import" &&
    path[1] === "csv" &&
    path[2] === "sessions" &&
    path.length === 5 &&
    isId(path[3]) &&
    path[4] === "error-report"
  )
    return normalizedMethod === "GET";
  if (exact(path, "import", "csv", "history")) return normalizedMethod === "GET";

  if (exact(path, "restore", "upload")) return normalizedMethod === "POST";
  if (
    path[0] === "restore" &&
    path[1] === "sessions" &&
    path.length === 4 &&
    isId(path[2]) &&
    path[3] === "commit"
  )
    return normalizedMethod === "POST";
  if (path[0] === "restore" && path[1] === "sessions" && path.length === 3 && isId(path[2]))
    return normalizedMethod === "GET";
  if (exact(path, "restore", "history")) return normalizedMethod === "GET";

  if (exact(path, "notifications")) return normalizedMethod === "GET";
  if (exact(path, "notifications", "unread-count")) return normalizedMethod === "GET";
  if (exact(path, "notifications", "read-all") || exact(path, "notifications", "dismiss-all"))
    return normalizedMethod === "POST";
  if (path[0] === "notifications" && path.length === 3 && isId(path[1]) && path[2] === "read")
    return normalizedMethod === "PATCH";
  if (path[0] === "notifications" && path.length === 3 && isId(path[1]) && path[2] === "dismiss")
    return normalizedMethod === "POST";

  if (exact(path, "account-providers")) return normalizedMethod === "GET";

  if (path[0] === "transactions" && path.length === 3 && isId(path[1]) && path[2] === "reset-from-source")
    return normalizedMethod === "POST";

  if (exact(path, "banks", "mufg", "setup")) return normalizedMethod === "GET";
  if (
    exact(path, "banks", "mufg", "imports", "preview") ||
    exact(path, "banks", "mufg", "imports", "commit") ||
    exact(path, "banks", "mufg", "imports", "reset")
  )
    return normalizedMethod === "POST";
  if (exact(path, "banks", "mufg", "rules")) return normalizedMethod === "GET" || normalizedMethod === "POST";
  if (path[0] === "banks" && path[1] === "mufg" && path[2] === "rules" && path.length === 4 && isId(path[3]))
    return normalizedMethod === "PATCH";
  if (
    path[0] === "banks" &&
    path[1] === "mufg" &&
    path[2] === "rules" &&
    path.length === 5 &&
    isId(path[3]) &&
    path[4] === "delete"
  )
    return normalizedMethod === "POST";
  if (exact(path, "banks", "mufg", "rule-templates")) return normalizedMethod === "GET";
  if (
    path[0] === "banks" &&
    path[1] === "mufg" &&
    path[2] === "rule-templates" &&
    path.length === 5 &&
    isId(path[3]) &&
    path[4] === "enable"
  )
    return normalizedMethod === "POST";

  return false;
}

export type MutationContentType = "json" | "multipart";

export function mutationContentType(path: readonly string[]): MutationContentType {
  if (exact(path, "transactions", "import", "pdf", "preview")) return "multipart";
  if (exact(path, "banks", "mufg", "imports", "preview")) return "multipart";
  if (exact(path, "import", "csv", "upload")) return "multipart";
  if (exact(path, "restore", "upload")) return "multipart";
  if (
    path[0] === "receipts" &&
    ((path.length === 3 && isId(path[1]) && path[2] === "binary") ||
      (path.length === 5 && isId(path[1]) && path[2] === "assets" && isId(path[3]) && path[4] === "binary"))
  )
    return "multipart";
  return "json";
}

export function isPrefetchRequest(request: Request): boolean {
  for (const header of ["purpose", "sec-purpose", "x-purpose", "x-moz"]) {
    const value = request.headers.get(header);
    if (value && value.toLowerCase().includes("prefetch")) {
      return true;
    }
  }
  return false;
}
