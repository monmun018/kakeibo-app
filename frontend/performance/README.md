# React render comparison

From `frontend`, install the locked dependencies with `npm ci`, then run:

```sh
node performance/compare.mjs
# Optional explicit refs and sample counts (minimum 5 samples, 1 warmup):
PROFILE_SAMPLES=30 PROFILE_WARMUP=5 node performance/compare.mjs <before-ref> <after-ref>
```

Default refs are the base and head of PR #186. The runner profiles real historical
components in temporary detached worktrees, with the same installed dependencies
(lockfiles must match). It cleans up the worktrees even if an assertion fails.
Git needs access to historical blobs in a partial clone. Use the repository's
required Node version (`>=24.22.1 <25` on `master`; historical baseline refs
allowed `>=24.19.0 <25`).

Results: `artifacts/render-profiler/comparison.md` and `comparison.json` (override
with `PROFILE_REPORT_DIR`). JSON includes each commit's phase, `actualDuration`
and committed DOM state. Warmups are excluded. Each measured sample sums render
durations across its commits; the report gives nearest-rank median/p95.

Scenarios:

- Mobile menu opens, route changes, and returning does not reopen the old menu.
  Measure route updates after opening, including transition teardown.
- Transaction filter receives a new account prop and applies the new value.
  Measure the prop change and apply action after initial mount settles.
- Export mounts with API fixtures, submits a queued job, polls to completion,
  and stops polling. Measure the entire flow, including mount.

Mocks cover API data, notifications, localization and Next Link; the components,
Headless UI and React Query are real. A fresh QueryClient per sample avoids
cross-sample cache reuse. Scheduling timers are fake; React's performance clock
remains real. There is no StrictMode or React Compiler in this isolated Vitest
harness. Timings are diagnostic, never absolute CI thresholds. Run again with
reversed refs to check run-order noise.

This measures React render work in development/jsdom. It does **not** measure
paint, layout, network latency, INP, or production browser experience. A stale
committed DOM snapshot does not establish that the user saw a stale frame.
The benchmark is excluded from ordinary `npm test`; it requires the explicit
config `performance/vitest.config.mts`.

For the subsequently requested production-browser comparison, see
[Playwright harness](browser/README.md). It uses the same historical refs and
adds screen/action timings, screenshots, video and traces for desktop/mobile.
