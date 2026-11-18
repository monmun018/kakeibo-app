# Post-Merge AGY Worker Review Fixes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the post-merge process-lifecycle, descendant-cleanup, and PR-body revalidation findings reported against PR #107.

**Architecture:** Keep `tools/agy-worker` as the process boundary. Capture the provider process-group ID once after spawning, use it for every cleanup signal, verify the group after pipe collection, and install temporary wrapper signal handlers that terminate and reap the provider before exiting. Keep the PR issue-link check self-contained in GitHub Actions and add the `edited` event to its trigger list.

**Tech Stack:** Bash, Python 3 standard library, Python `unittest`, GitHub Actions YAML.

**Spec:** GitHub Issue #108, based on post-merge review comments on PR #107.

## Global Constraints

- Preserve the existing `WorkerRequest` contract, timeout exit code `124`, redaction behavior, and explicit executable/path requirements.
- Do not change application code, database schema, or unrelated workflows.
- Provider descendants must not survive wrapper timeout or cancellation cleanup.
- Every material milestone must be logged on Issue #108; the follow-up PR must contain `Closes #108`.

---

### Task 1: Make timeout cleanup use a stable process-group ID

**Files:**
- Modify: `tools/agy-worker`
- Test: `tools/tests/test_agy_worker.py`

**Interfaces:**
- Consumes: provider command, request timeout, and existing process-group lifecycle.
- Produces: bounded timeout cleanup that uses one captured PGID for `SIGTERM` and `SIGKILL`, then reaps all captured output.

- [ ] **Step 1: Write failing regression coverage**

Add providers that start a child ignoring `SIGTERM` while the provider exits after receiving the first signal: one child keeps the captured pipes open, and one redirects both pipes before remaining alive. Assert the wrapper returns `124` within a bounded interval and kills the surviving process group in both cases.

- [ ] **Step 2: Run the focused test and verify it fails**

Run:

```bash
python3 -m unittest tools.tests.test_agy_worker.AgyWorkerContractTests.test_kills_stubborn_provider_group_on_timeout -v
```

Expected: the pipe-holding scenario is timing-sensitive on this host, while the redirected-pipe scenario fails because the current implementation returns after provider EOF without checking whether a descendant remains in the captured process group.

- [ ] **Step 3: Implement stable PGID cleanup**

Capture `process_group_id = os.getpgid(provider_process.pid)` immediately after `Popen`, pass that integer to cleanup helpers, send `SIGTERM`, wait the grace period, then send `SIGKILL` to the same PGID if needed. After every successful `communicate()`, probe the captured PGID with signal 0 and send `SIGKILL` if any descendant remains. Always use bounded collection/reap attempts.

- [ ] **Step 4: Run the focused test and verify it passes**

Run the same focused command; expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add tools/agy-worker tools/tests/test_agy_worker.py
git commit -m "fix(process): preserve provider group during timeout cleanup"
```

### Task 2: Forward wrapper cancellation to the provider group

**Files:**
- Modify: `tools/agy-worker`
- Test: `tools/tests/test_agy_worker.py`
- Modify: `AGENT-RULES.md`

**Interfaces:**
- Consumes: captured provider process and PGID from Task 1.
- Produces: `SIGTERM`/`SIGINT` cancellation handling that terminates the provider group, reaps it, and exits with a nonzero signal-compatible result.

- [ ] **Step 1: Write failing regression coverage**

Start the wrapper with a provider that records a signal and keeps a child alive. Send `SIGTERM` to the wrapper and assert the wrapper exits promptly, the provider receives termination, and the child is no longer running.

- [ ] **Step 2: Run the focused test and verify it fails**

Run:

```bash
python3 -m unittest tools.tests.test_agy_worker.AgyWorkerContractTests.test_forwards_cancellation_to_provider_group -v
```

Expected: FAIL because the current wrapper has no signal handler and can leave the provider group alive.

- [ ] **Step 3: Implement cancellation cleanup**

Install the temporary handlers before provider startup while cancellation signals are blocked, capture the provider PGID, then unblock the signals only after the group is observable. Unblock the inherited signal mask in the provider child before `exec`. When cancellation starts, block both cancellation signals atomically before switching either handler to `SIG_IGN`; guard the handler against re-entry so repeated signals cannot interrupt cleanup. The handler must signal the captured PGID, wait with the existing grace period, force-kill the same PGID if necessary, reap the child, and exit with a nonzero cancellation code. Restore/default handlers only after provider cleanup is complete; do not run cleanup twice concurrently.

- [ ] **Step 4: Document the cancellation contract**

Update `AGENT-RULES.md` to state that wrapper cancellation forwards to the provider group and reaps the provider before returning.

- [ ] **Step 5: Add startup/repeated-cancellation regression coverage and run focused/full tooling tests**

```bash
python3 -m unittest tools.tests.test_agy_worker.AgyWorkerContractTests.test_forwards_cancellation_to_provider_group -v
python3 -m unittest tools.tests.test_agy_worker.AgyWorkerContractTests.test_cleans_provider_when_cancelled_during_startup -v
python3 -m unittest tools.tests.test_agy_worker.AgyWorkerContractTests.test_ignores_repeated_cancellation_signals_during_cleanup -v
python3 -m unittest discover -s tools/tests -p 'test_*.py' -v
```

Expected: all pass.

- [ ] **Step 6: Commit**

```bash
git add tools/agy-worker tools/tests/test_agy_worker.py AGENT-RULES.md
git commit -m "fix(process): forward wrapper cancellation to provider"
```

### Task 3: Revalidate edited PR bodies

**Files:**
- Modify: `.github/workflows/pr-issue-link.yml`

**Interfaces:**
- Consumes: GitHub pull-request activity payload.
- Produces: the existing `Require Closes issue reference` check rerunning whenever the PR body is edited.

- [ ] **Step 1: Add `edited` to the trigger list**

Extend the existing `pull_request.types` list with `edited`, preserving all current lifecycle events and the self-contained validation step.

- [ ] **Step 2: Verify the workflow and local contract**

Run:

```bash
grep -n "edited" .github/workflows/pr-issue-link.yml
python3 tools/check_pr_issue_link.py --body 'Closes #108'
git diff --check
```

Expected: `edited` is present, the valid body passes, and the diff has no whitespace errors.

- [ ] **Step 3: Commit**

```bash
git add .github/workflows/pr-issue-link.yml
git commit -m "fix(ci): revalidate edited pull request bodies"
```

### Task 4: Final verification and follow-up handoff

**Files:**
- Modify: `docs/90_archive/superpowers/plans/2026-08-29-post-merge-agy-worker-review.md`

- [ ] **Step 1: Run the complete relevant verification**

```bash
python3 -m unittest discover -s tools/tests -p 'test_*.py' -v
bash -n tools/agy-worker
git diff --check origin/master...HEAD
```

- [ ] **Step 2: Review the final diff**

Confirm only the wrapper, its tests, the workflow, the rule documentation, and this plan changed. Check signal safety, process-group cleanup, bounded waits, and compatibility with the existing exit-code contract.

- [ ] **Step 3: Update Issue #108 and open the PR**

Log `Status`, `Changes`, `Verification`, and `Risks/Blockers` on Issue #108. Set its Project item to `In review`, open a PR containing `Closes #108`, and include the verification results in the PR body.
