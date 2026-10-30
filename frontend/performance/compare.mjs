import { execFileSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const frontend = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const repository = path.dirname(frontend);
const beforeRef = process.argv[2] || "5d54e8a8aa9990887684714fbfa87f4d8abf159f";
const afterRef = process.argv[3] || "abfee211dc9db27786167fc3ab1d1c12e94cb47d";
const output = path.resolve(
  process.env.PROFILE_REPORT_DIR || path.join(frontend, "artifacts/render-profiler"),
);
const temporary = fs.mkdtempSync(path.join(os.tmpdir(), "kakeibo-profiler-"));
const worktrees = [];
const git = (...args) => execFileSync("git", args, { cwd: repository, encoding: "utf8" }).trim();
const percentile = (values, fraction) =>
  [...values].sort((a, b) => a - b)[Math.ceil(values.length * fraction) - 1];

fs.mkdirSync(output, { recursive: true });
try {
  const versions = [];
  for (const [label, ref] of [
    ["before", beforeRef],
    ["after", afterRef],
  ]) {
    const sha = git("rev-parse", "--verify", `${ref}^{commit}`);
    if (
      git("show", `${sha}:frontend/package-lock.json`) !==
      fs.readFileSync(path.join(frontend, "package-lock.json"), "utf8").trim()
    ) {
      throw new Error(
        `${label}: lockfile differs from installed harness dependencies; install/run in a matching environment.`,
      );
    }
    const worktree = path.join(temporary, label);
    git("worktree", "add", "--detach", worktree, sha);
    worktrees.push(worktree);
    const source = path.join(worktree, "frontend");
    fs.symlinkSync(path.join(frontend, "node_modules"), path.join(source, "node_modules"), "dir");
    const resultPath = path.join(temporary, `${label}.json`);
    console.log(`Profiling ${label}: ${sha}`);
    execFileSync(
      process.execPath,
      [
        path.join(frontend, "node_modules/vitest/vitest.mjs"),
        "run",
        "--config",
        "performance/vitest.config.mts",
      ],
      {
        cwd: frontend,
        stdio: "inherit",
        env: { ...process.env, PROFILE_SOURCE_ROOT: source, PROFILE_OUTPUT: resultPath },
      },
    );
    const result = JSON.parse(fs.readFileSync(resultPath, "utf8"));
    if (result.samples.length !== result.sampleCount * 3)
      throw new Error(`${label}: incomplete sample output`);
    versions.push({ label, sha, ...result });
  }
  const scenarios = [...new Set(versions[0].samples.map((sample) => sample.scenario))];
  const rows = scenarios.map((scenario) => {
    const metrics = versions.map((version) => {
      const samples = version.samples.filter((sample) => sample.scenario === scenario);
      const durations = samples.map((sample) =>
        sample.commits.reduce((sum, commit) => sum + commit.actualDuration, 0),
      );
      const commits = samples.map((sample) => sample.commits.length);
      return {
        commitsMedian: percentile(commits, 0.5),
        commitsP95: percentile(commits, 0.95),
        durationMedianMs: percentile(durations, 0.5),
        durationP95Ms: percentile(durations, 0.95),
      };
    });
    return { scenario, before: metrics[0], after: metrics[1] };
  });
  const report = {
    generatedAt: new Date().toISOString(),
    node: process.version,
    platform: `${process.platform}/${process.arch}`,
    react: JSON.parse(fs.readFileSync(path.join(frontend, "node_modules/react/package.json"), "utf8"))
      .version,
    mode: "React development profiling, jsdom, no StrictMode or React Compiler; API fixtures, real performance.now, fake scheduling timers",
    limitations:
      "actualDuration measures React render work, not commit/paint/INP or production browser UX. Sequential runs can have order/machine noise. Commit snapshots are committed DOM, not proof of a visible frame. No timing-based CI gate.",
    rows,
    versions,
  };
  fs.writeFileSync(path.join(output, "comparison.json"), JSON.stringify(report, null, 2));
  const markdown = [
    "# Render Profiler — PR #186",
    "",
    `Before: \`${versions[0].sha}\`  After: \`${versions[1].sha}\``,
    "",
    `Node ${report.node}; React ${report.react}; ${versions[0].sampleCount} samples + ${versions[0].warmupCount} warmups per scenario/version.`,
    "",
    "| Scenario | Commits median before → after | Commits p95 before → after | Render median ms before → after | Render p95 ms before → after |",
    "| --- | --- | --- | --- | --- |",
    ...rows.map(
      ({ scenario, before, after }) =>
        `| ${scenario} | ${before.commitsMedian} → ${after.commitsMedian} | ${before.commitsP95} → ${after.commitsP95} | ${before.durationMedianMs.toFixed(3)} → ${after.durationMedianMs.toFixed(3)} | ${before.durationP95Ms.toFixed(3)} → ${after.durationP95Ms.toFixed(3)} |`,
    ),
    "",
    report.mode,
    "",
    report.limitations,
    "",
    "All scenario assertions passed on both versions. See comparison.json for every sample and intermediate committed DOM state.",
    "",
  ].join("\n");
  fs.writeFileSync(path.join(output, "comparison.md"), markdown);
  console.log(markdown);
} finally {
  for (const worktree of worktrees.reverse()) {
    // Remove only the dependency symlink we created; the worktree remains clean.
    fs.unlinkSync(path.join(worktree, "frontend/node_modules"));
    git("worktree", "remove", worktree);
  }
  fs.rmSync(temporary, { recursive: true, force: true });
}
