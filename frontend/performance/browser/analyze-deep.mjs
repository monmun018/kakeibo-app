import fs from "node:fs";
import path from "node:path";
import { metricKeys, validateDeepData } from "./deep-data.mjs";
const root = path.resolve(process.env.DEEP_REPORT_DIR || "artifacts/deep-profile");
const data = JSON.parse(fs.readFileSync(path.join(root, "raw.json")));
validateDeepData(data);
const median = (values) => {
  const a = [...values].sort((a, b) => a - b);
  if (a.length === 0) return null;
  return (a[Math.floor((a.length - 1) / 2)] + a[Math.ceil((a.length - 1) / 2)]) / 2;
};
let seed = 42;
const random = () => (seed = (1664525 * seed + 1013904223) >>> 0) / 4294967296;
const rows = data.screens.map((screen) => {
  const samples = Object.fromEntries(
    ["before", "after"].map((version) => [
      version,
      data.samples
        .filter((x) => x.version === version && x.screen === screen.id)
        .sort((a, b) => a.round - b.round),
    ]),
  );
  const deltas = samples.after.map((s, i) => s.readyMs - samples.before[i].readyMs);
  const bootstrap = Array.from({ length: 10000 }, () =>
    median(deltas.map(() => deltas[Math.floor(random() * deltas.length)])),
  ).sort((a, b) => a - b);
  const metrics = {};
  for (const key of metricKeys) {
    metrics[key] = Object.fromEntries(
      ["before", "after"].map((version) => [
        version,
        median(samples[version].map((s) => s[key]).filter(Number.isFinite)),
      ]),
    );
  }
  return {
    screen: screen.id,
    n: deltas.length,
    metrics,
    pairedDeltaMs: median(deltas),
    pairedBootstrap95Ms: [bootstrap[250], bootstrap[9749]],
    blocksOf10MedianDeltaMs: Array.from({ length: Math.ceil(deltas.length / 10) }, (_, i) =>
      median(deltas.slice(i * 10, i * 10 + 10)),
    ),
  };
});
const profiles = data.profiles.map((result) => {
  const profile = JSON.parse(fs.readFileSync(path.join(root, `${result.prefix}.cpuprofile`)));
  const time = new Map();
  for (let i = 0; i < profile.samples.length; i++)
    time.set(profile.samples[i], (time.get(profile.samples[i]) || 0) + profile.timeDeltas[i]);
  const hotFrames = profile.nodes
    .map((n) => ({ ...n.callFrame, selfMs: (time.get(n.id) || 0) / 1000 }))
    .sort((a, b) => b.selfMs - a.selfMs)
    .slice(0, 30);
  const trace = JSON.parse(fs.readFileSync(path.join(root, `${result.prefix}.trace.json`)));
  const thread = trace.traceEvents.find(
    (e) => e.ph === "M" && e.name === "thread_name" && e.args.name === "CrRendererMain",
  );
  const totals = {};
  for (const event of trace.traceEvents) {
    if (event.ph === "X" && event.pid === thread.pid && event.tid === thread.tid)
      totals[event.name] = (totals[event.name] || 0) + event.dur / 1000;
  }
  // Individual trace categories can nest; do not sum them into a total.
  return {
    screen: result.screen,
    version: result.version,
    round: result.round,
    prefix: result.prefix,
    hotFrames,
    rendererMainEventsMs: totals,
    scriptMs: result.ScriptDurationMs,
    taskMs: result.TaskDurationMs,
  };
});
fs.writeFileSync(
  path.join(root, "summary.json"),
  JSON.stringify({ rows, profiles, storageProbes: data.storageProbes }, null, 2),
);
for (const row of rows) console.log(JSON.stringify(row));
for (const p of profiles.filter((p) => p.round === 0))
  console.log("CPU", p.screen, p.version, JSON.stringify(p.hotFrames.slice(0, 6)));
console.log("Storage probes:", JSON.stringify(data.storageProbes));
