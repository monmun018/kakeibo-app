import fs from "node:fs";
import path from "node:path";

const variants = process.argv.slice(2);
const baseDir = path.resolve(process.cwd(), "artifacts/notifications-benchmark");
const dirs = variants.length ? variants : fs.readdirSync(baseDir).sort();

const reports = [];
for (const v of dirs) {
  const file = path.join(baseDir, v, "report.json");
  if (fs.existsSync(file)) {
    reports.push(JSON.parse(fs.readFileSync(file, "utf8")));
  }
}

function fmt(val, suffix = " ms") {
  return val === null || val === undefined ? "—" : `${val}${suffix}`;
}

function fmtSeries(s) {
  if (!s || !s.n) return "—";
  return `p50=${s.p50} / p95=${s.p95} / p99=${s.p99} ms (n=${s.n})`;
}

const lines = ["# Notification & SSE Benchmark Report (#251)", ""];
for (const r of reports) {
  const m = r.meta;
  const w = r.workloads;
  lines.push(`## Variant: \`${m.variant}\``);
  lines.push(`- SHA: \`${m.sha}\``);
  lines.push(`- Base URL: \`${m.baseUrl}\``);
  lines.push(`- Polling: frontend=${m.frontendPollMs}ms, outbox=${m.outboxPollMs}ms, export=${m.exportPollMs}ms, coalesce=${m.coalesceMs}ms`);
  lines.push(`- Proxy / Topology: ${m.proxy} | ${m.replicas}`);
  lines.push(
    `- Network/Clock: HTTP RTT ${fmtSeries(m.httpRttMs)}, psql RTT=${m.clockCalibration?.psqlRttMedianMs}ms, clockOffset=${m.clockCalibration?.offsetMs}ms (after=${m.clockCalibrationAfter?.offsetMs}ms)`,
  );
  lines.push("");
  if (w.w1SingleExport) {
    lines.push("### W1: Single Export");
    lines.push(`- \`job COMPLETED -> inbox commit\`: ${fmtSeries(w.w1SingleExport.jobCompletedToInboxCommitMs)}`);
    lines.push(`- \`inbox commit -> badge render\`: ${fmtSeries(w.w1SingleExport.inboxCommitToBadgeMs)}`);
    lines.push(`- \`toast -> badge render\`: ${fmtSeries(w.w1SingleExport.toastToBadgeMs)}`);
    lines.push(`- REST parity: ${w.w1SingleExport.allMatchedRest ? "PASS" : "FAIL"}`);
    lines.push("");
  }
  if (w.w2Burst) {
    lines.push("### W2: Burst 10 / 100");
    lines.push("| Burst | FirstCommit→Badge | LastCommit→Badge | Unread GET (burst) | List GET (burst) | Open Drawer Unread/List GET | LoadMore GET | REST Parity |");
    lines.push("| --- | --- | --- | --- | --- | --- | --- | --- |");
    for (const b of w.w2Burst) {
      lines.push(
        `| ${b.burstSize} | ${fmt(b.firstCommitToBadgeMs)} | ${fmt(b.lastCommitToBadgeMs)} | ${b.unreadGetsDuringBurst} | ${b.listGetsDuringBurst} | ${b.drawerOpenUnreadGets} / ${b.drawerOpenListGets} | ${b.loadMoreListGets} | ${b.matchesRest ? "PASS" : "FAIL"} |`,
      );
    }
    lines.push("");
  }
  if (w.w3DrawerReopenCachedFilters) {
    const d = w.w3DrawerReopenCachedFilters;
    lines.push("### W3: Drawer Reopen (Cached Filters)");
    lines.push(`- DOM badge 1s after open: ${d.domBadgeWithin1sAfterOpen}/${d.expectedCount} (unreadRefetchedOnOpen=${d.unreadRefetchedOnOpen}, listGetsOnOpen=${d.listGetsOnOpen}, listGetsAfterSwitchUnread=${d.listGetsAfterSwitchUnread})`);
    lines.push("");
  }
  if (w.w4InflightGetRace) {
    const r4 = w.w4InflightGetRace;
    lines.push("### W4: Commit While GET In-Flight");
    lines.push(`- Badge 5s after stale GET: ${r4.badge5sAfterStaleResponse} (convergedWithin5s=${r4.convergedTo2Within5s}, timeToConverge=${fmt(r4.staleResponseToConvergenceMs)}, restMatch=${r4.matchesRest})`);
    lines.push("");
  }
  if (w.w5MultiTabAndIsolation) {
    const m5 = w.w5MultiTabAndIsolation;
    lines.push("### W5: Multi-Tab & User Isolation");
    lines.push(`- Tab1 MarkAllRead -> Tab2 synced: ${fmt(m5.tab1ActionToTab2SyncedMs)}, isolated=${m5.isolated}`);
    lines.push("");
  }
  if (w.w6IdleAndReconnect) {
    const i6 = w.w6IdleAndReconnect;
    lines.push("### W6: Idle Polling & Reconnect");
    lines.push(`- Idle 65s GETs: unread=${i6.idleUnreadGets}, list=${i6.idleListGets}, sse=${i6.sseConnectionsObserved}`);
    lines.push(`- Offline->Online reconnectToBadge: ${fmt(i6.reconnectToBadgeMs)}, commitToBadge=${fmt(i6.commitToBadgeMs)}, unreadGets=${i6.unreadGetsDuringReconnect}`);
    lines.push("");
  }
}

const outPath = path.join(baseDir, "summary.md");
fs.mkdirSync(baseDir, { recursive: true });
fs.writeFileSync(outPath, lines.join("\n"));
console.log(lines.join("\n"));
