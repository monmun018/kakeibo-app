import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const frontend = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const root = path.join(frontend, "artifacts/browser-comparison");
const percentile = (values, p) =>
  values.length ? [...values].sort((a, b) => a - b)[Math.ceil(values.length * p) - 1] : null;
function walk(directory) {
  if (!fs.existsSync(directory)) return [];
  return fs
    .readdirSync(directory, { withFileTypes: true })
    .flatMap((entry) =>
      entry.isDirectory()
        ? walk(path.join(directory, entry.name))
        : entry.name === "measure.json"
          ? [path.join(directory, entry.name)]
          : [],
    );
}
const versions = Object.fromEntries(
  ["before", "after"].map((version) => {
    const files = walk(path.join(root, version, "results")).sort(
      (a, b) => fs.statSync(b).mtimeMs - fs.statSync(a).mtimeMs,
    );
    const unique = new Map();
    for (const file of files) {
      const result = JSON.parse(fs.readFileSync(file));
      const key = `${result.scenario}|${result.viewport}`;
      if (!unique.has(key))
        unique.set(key, { ...result, artifactDirectory: path.relative(root, path.dirname(file)) });
    }
    return [version, [...unique.values()]];
  }),
);
const keys = [
  ...new Set(
    Object.values(versions)
      .flat()
      .map((row) => `${row.scenario}|${row.viewport}`),
  ),
];
const rows = keys.map((key) => {
  const [scenario, viewport] = key.split("|");
  const row = { scenario, viewport };
  for (const version of ["before", "after"]) {
    const result = versions[version].find((r) => r.scenario === scenario && r.viewport === viewport);
    const samples = result?.samples || [];
    row[version] = {
      status: result?.status || "missing",
      n: samples.length,
      medianMs: percentile(
        samples.map((s) => s.durationMs),
        0.5,
      ),
      p95Ms: percentile(
        samples.map((s) => s.durationMs),
        0.95,
      ),
      medianLcpMs: percentile(samples.map((s) => s.lcp).filter(Number.isFinite), 0.5),
      medianCls: percentile(
        samples.map((s) => s.cls),
        0.5,
      ),
      medianLongTaskMs: percentile(
        samples.map((s) => s.longTaskMs),
        0.5,
      ),
      medianRequests: percentile(
        samples.map((s) => s.requests.filter((r) => !r.path.startsWith("/internal/bff/auth")).length),
        0.5,
      ),
      artifactDirectory: result?.artifactDirectory,
    };
  }
  return row;
});
const format = (value) => (value === null ? "—" : value.toFixed(0));
const markdown = [
  "# Playwright before/after — PR #186",
  "",
  "Before: `5d54e8a8aa9990887684714fbfa87f4d8abf159f`; after: `abfee211dc9db27786167fc3ab1d1c12e94cb47d`.",
  "",
  "Next production + Webpack + React Compiler; Chromium desktop 1440×900 and mobile emulation 390×844, one worker, same local Redis/BFF and fixture API (30ms response delay). Five measured samples + one warmup per case/version. Evidence recording is limited to the excluded warmup.",
  "",
  "Load = navigation start until required API/screen state is ready + two animation frames. Action = actual DOM event until asserted state + two animation frames. These are lab measurements, not INP or production backend latency. p95 of five samples is the maximum. No CPU/network throttling; mobile is emulation, not physical hardware.",
  "",
  "| Screen / operation | Viewport | Before median ms | After median ms | Before p95 ms | After p95 ms | Status before / after |",
  "| --- | --- | ---: | ---: | ---: | ---: | --- |",
  ...rows.map(
    (r) =>
      `| ${r.scenario} | ${r.viewport} | ${format(r.before.medianMs)} | ${format(r.after.medianMs)} | ${format(r.before.p95Ms)} | ${format(r.after.p95Ms)} | ${r.before.status} / ${r.after.status} |`,
  ),
  "",
  "Raw JSON includes LCP candidates, CLS, long tasks, API counts, browser errors and each sample. Warmup screenshots, trace.zip and WebM videos are alongside each test's measure.json.",
  "",
];
fs.writeFileSync(
  path.join(root, "comparison.json"),
  JSON.stringify({ generatedAt: new Date().toISOString(), node: process.version, rows, versions }, null, 2),
);
fs.writeFileSync(path.join(root, "comparison.md"), markdown.join("\n"));
const escape = (value) =>
  String(value).replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll('"', "&quot;");
const gallery = rows
  .filter((r) => r.scenario.startsWith("load:"))
  .map(
    (r) => `
<section data-viewport="${escape(r.viewport)}"><h2>${escape(r.scenario)} · ${escape(r.viewport)}</h2>
<div class="pair">${["before", "after"].map((version) => `<figure><figcaption>${version}: ${format(r[version].medianMs)} ms (${escape(r[version].status)})</figcaption><a href="${escape(r[version].artifactDirectory)}/screen.png"><img loading="lazy" src="${escape(r[version].artifactDirectory)}/screen.png" alt="${escape(r.scenario)} ${version}"></a><p><a href="${escape(r[version].artifactDirectory)}/trace.zip">Playwright trace</a></p></figure>`).join("")}</div></section>`,
  )
  .join("\n");
fs.writeFileSync(
  path.join(root, "comparison.html"),
  `<!doctype html><html lang="vi"><meta charset="utf-8"><title>PR 186 — before / after</title>
<style>body{font:15px system-ui;max-width:1500px;margin:30px auto;padding:20px;color:#17362e}section{border-top:1px solid #ccc;padding:20px 0}.pair{display:grid;grid-template-columns:1fr 1fr;gap:20px}figure{margin:0}img{max-width:100%;border:1px solid #ddd}figcaption{font-weight:600;margin:10px 0}select{padding:8px}h1{font-size:26px}</style>
<h1>PR #186 — ảnh trước / sau</h1><p>Ảnh chụp warmup, không phải pixel-diff tự động. Median chỉ là số đo phòng thử nghiệm; xem <a href="comparison.md">bảng kết quả</a> và <a href="comparison.json">dữ liệu gốc</a>.</p>
<label>Lọc viewport <select id="filter"><option value="all">Tất cả</option><option>desktop</option><option>mobile</option></select></label>
${gallery}<script>document.querySelector('#filter').onchange=e=>document.querySelectorAll('section').forEach(s=>s.hidden=e.target.value!=='all'&&s.dataset.viewport!==e.target.value)</script></html>`,
);
console.log(`${rows.length} comparisons written to ${root}/comparison.md`);
