# Browser comparison for PR #186

For the deeper follow-up, run `node performance/browser/deep-profile.mjs` after
the same local-service setup, then `node performance/browser/analyze-deep.mjs`.
Defaults: 30 interleaved pairs per desktop route, 5 warmup pairs, separate CDP CPU
profiles/Chrome traces. See `docs/20_engineering/frontend/deep-profile-pr186.md`
at repository root for results and issue links. `money-intl-microbench.mjs` is a
separate formatter-reuse experiment, not a page-level performance claim.

This suite runs real, production Next.js screens, BFF authentication and Redis
sessions in Chromium. Only the upstream business API is replaced by
`fixture-server.mjs`, bound to loopback, with identical fixtures and 30ms delay.
No live user data or credentials are required.

## Prerequisites and setup

Use Node `>=24.22.1 <25` (`master` engine range; historical baseline refs
allowed `>=24.19.0 <25`) and `npm ci` in `frontend`. Install Chromium with
`npx playwright install chromium` (or use `PLAYWRIGHT_BROWSERS_PATH`).

Create two disposable Git worktrees, with local copies of the locked
`node_modules` directory. Turbopack cannot follow dependency symlinks outside its
root, so do not use the symlink setup from the Profiler harness here.

- Before: `5d54e8a8aa9990887684714fbfa87f4d8abf159f`
- After: `abfee211dc9db27786167fc3ab1d1c12e94cb47d`

Build each worktree's `frontend` with `npx next build --webpack`. Both must use
the same bundler and lockfile. The measured run used Webpack for both, retaining
React Compiler, because the initial before Turbopack build failed in the Google
font resolver. Build needs Google font download access.

Start a disposable Redis, e.g. `docker run --rm -p 127.0.0.1:16379:6379 redis:7-alpine`.
Start the fixture API from this harness's `frontend`:

```sh
node performance/browser/fixture-server.mjs
```

Start each built worktree in its own terminal, using port 3101 for before and
3102 for after. Example before command (substitute both 3101 values for after):

```sh
APP_ORIGIN=http://127.0.0.1:3101 \
INTERNAL_API_BASE_URL=http://127.0.0.1:4310 \
BFF_SHARED_SECRET=local-browser-fixture \
SESSION_STORE_DRIVER=redis REDIS_URL=redis://127.0.0.1:16379 \
npx next start -H 127.0.0.1 -p 3101
```

The shared secret and tokens are deliberately synthetic test-only values. Keep
these servers on loopback. Production source and auth policies are unchanged.

## Run sequentially

From this harness's `frontend`, with no other benchmark/build/test using CPU:

```sh
BROWSER_VERSION=before BROWSER_BASE_URL=http://127.0.0.1:3101 \
  npx playwright test --config performance/browser/playwright.config.mjs
BROWSER_VERSION=after BROWSER_BASE_URL=http://127.0.0.1:3102 \
  npx playwright test --config performance/browser/playwright.config.mjs
node performance/browser/summarize.mjs
```

The fixture backend is shared and resets per sample. Never run the two versions
or additional browser workers in parallel. Default: five measured samples plus
one excluded warmup per case, fresh browser context, English, desktop 1440x900
and Pixel-style mobile emulation 390x844. Override `BROWSER_SAMPLES` and
`BROWSER_WARMUP` consistently for both versions. Mobile is emulation, not a real
phone; no CPU or network throttling is applied.

20 screen-load cases and 13 action cases cover the changed feature families.
Opening the mobile menu is mobile-only (one intentional desktop skip). Data
fixtures include 24 transactions, two accounts, three categories, one budget,
an empty PDF history/mail candidate queue, one mail run and one review-ready
receipt. Receipt detail has no image, so image zoom/rotation is not covered.

The browser suite does not test real backend parsing, OCR, delivery of SSE events,
or every destructive import/restore/delete path. CSV/PDF cases test upload and
preview UI against fixed API responses, not parser performance.

## Metrics and artifacts

`frontend/artifacts/browser-comparison/comparison.md` contains the full per-screen,
per-action table, with desktop/mobile median and p95. `comparison.json` retains
all samples, request counts, LCP candidates, CLS, long tasks and errors.

- Load: navigation start → required API/screen state ready + two RAF callbacks.
- Action: actual DOM click/input/change event → target state + two RAF callbacks.
- These are lab response metrics, **not INP**, physical display paint timestamps,
  or production backend latency. Five-sample p95 is the maximum; small differences
  are noise, not a reliable optimization claim.
  The target DOM state plus two RAF callbacks does not wait for every CSS
  transition to finish; inspect the warmup video for the complete animation.
- Menu timing covers opening More; route change/back is additional correctness
  validation. CSV timing covers upload→mapping; reset is additional validation.
- Export checks QUEUED→PROCESSING→COMPLETED with real timers, and waits another
  2.2 seconds to assert polling stops. Stop-check wait is outside its duration.
  The fixture becomes COMPLETED on the second status fetch: this deliberately
  compares polling policies, not real export processing speed. A shorter duration
  must not be interpreted as faster backend work or lower React render cost.
- Profile save, transaction filter, language switch, backup history, account/rule
  dialogs, receipt filter, PDF preview, budget draft typing and month selection
  have explicit target-state predicates. Budget typing does not save a budget.

LCP/CLS/long-task and request-count fields on action samples cover the entire
document lifetime (including setup and validation), not just the timed action.

Each test has `measure.json`; its excluded warmup saves `screen.png`, `trace.zip`
and a WebM video. Open a trace with `npx playwright show-trace <path>/trace.zip`.
Failures save `failure.png`. Page exceptions, console errors and HTTP >=400 fail
the case. No timing threshold is used as a CI gate.

For a focused repeat, use a separate `--output` directory and `--reporter=list`
to preserve the main report. The summary picks the latest `measure.json` for a
scenario/viewport under a version's `results/` tree; this supports documented
harness-fix reruns without discarding all unaffected cases.

Stop the two Next processes, fixture server and disposable Redis after running.
Remove only your own disposable worktrees once their artifacts are preserved.

The calendar action derives its target from the displayed month. For a January
boundary check, use `BROWSER_CALENDAR_MONTH=2027-01` with
`--grep action:calendar-month`; the controlled month input is set after hydration,
before the measured action. Server/browser Date, performance clock and timers remain real.
Run `node --test performance/browser/deep-data.test.mjs` to check that interrupted,
duplicate-round or nonfinite timing data is rejected before generating a report.
