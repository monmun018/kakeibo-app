# Agent Workflow and AGY Wrapper Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make GitHub Issue + Kakeibo Project the source of truth for development work, make AGY worker management optional, and provide a repository-owned AGY wrapper with enforceable PR linkage.

**Architecture:** Keep orchestration policy in `AGENT-RULES.md`, with Issue/Project state and issue comments as the lifecycle record. Add a dependency-free Bash launcher at `tools/agy-worker` that validates the documented JSON request before delegating to an explicitly supplied provider command; add small, locally testable helpers for PR linkage validation and a PR checklist template.

**Tech Stack:** Bash, Python 3 standard library, Markdown, GitHub CLI for Project operations.

**Spec:** GitHub Issue #106 and its acceptance criteria.

## Global Constraints

- Issue #106 is the source of truth for this implementation and every milestone is logged there.
- AGY-management skills are optional; no rule may make them a universal prerequisite.
- The wrapper must not invent or silently discover an Antigravity provider executable.
- Provider commands, request files, logs, and worktrees must be explicit and must not contain secrets in repository files.
- PRs must contain `Closes #<issue-number>` and must move the Project item to `In review` during review.

---

### Task 1: Define the issue/project-first orchestration policy

**Files:**
- Modify: `AGENT-RULES.md`
- Modify: `AGENTS.md`

**Interfaces:**
- Produces the canonical workflow, issue-log format, Project status transitions, optional worker policy, and PR linkage contract consumed by contributors and agents.

- [ ] **Step 1: Record the current policy boundaries**

  Preserve Codex ownership, verification gates, isolation requirements, and worker-result handling while changing the lifecycle source of truth to Issue #106-style records.

- [ ] **Step 2: Rewrite the lifecycle sections**

  Document Issue → Project `In progress` → coding → PR `In review` → merge → closed/Done, including the minimum progress comment fields and the required `Closes #<issue-number>` syntax.

- [ ] **Step 3: Make AGY delegation explicitly optional**

  Keep the bounded-worker guidance available as an optional path, while documenting direct Codex implementation and native skills as valid alternatives. Remove mandatory wording that assumes AGY-management skills are installed.

- [ ] **Step 4: Document the repository wrapper contract**

  Point the policy at `tools/agy-worker`, describe explicit provider-command resolution, and state that missing provider tooling is a reported environment limitation.

- [ ] **Step 5: Update repository integration guidance**

  Make `AGENTS.md` point contributors to the Issue/Project workflow and the PR checklist/link check.

- [ ] **Step 6: Verify the policy text**

  Run:

  ```bash
  rg -n "Issue|Project|In progress|In review|Closes #|optional|tools/agy-worker" AGENT-RULES.md AGENTS.md
  ! rg -n "MUST.*AGY|AGY.*MUST|REQUIRED.*AGY-management" AGENT-RULES.md AGENTS.md
  ```

- [ ] **Step 7: Commit**

  ```bash
  git add AGENT-RULES.md AGENTS.md
  git commit -m "docs(process): adopt issue and project workflow"
  ```

### Task 2: Add and test the repository-owned AGY wrapper

**Files:**
- Create: `tools/agy-worker`
- Create: `tools/tests/test_agy_worker.py`

**Interfaces:**
- `tools/agy-worker run --input REQUEST.json --worker-command PROVIDER --logs-dir DIR`
- Request JSON requires `operation`, a non-empty string `task`, and an absolute existing `workspace`; optional `acceptanceCriteria`, positive `timeoutMs`, and object `metadata` are preserved for the provider. When present, `timeoutMs` bounds provider execution and returns exit code `124` after process-group cleanup.
- Provider receives the absolute request path as its first positional argument, `AGY_WORKER_INPUT`, and mandatory `AGY_WORKER_LOGS_DIR` in its environment.

- [ ] **Step 1: Write failing contract tests**

  Cover successful provider delegation, missing required fields, relative/nonexistent workspace, unsupported operation, missing input file, provider exit-code propagation, and optional log-directory creation.

- [ ] **Step 2: Run the focused tests to verify the initial failure**

  ```bash
  python3 -m unittest tools.tests.test_agy_worker -v
  ```

  Expected: FAIL because `tools/agy-worker` does not exist yet.

- [ ] **Step 3: Implement the dependency-free wrapper**

  Use strict Bash options, resolve repository-relative paths, validate JSON through Python 3 standard library code, reject implicit provider lookup, enforce non-empty `task`, honor positive `timeoutMs` with process-group cleanup and exit code `124`, pass through the explicit provider exit status, and write redacted diagnostic logs to the required `--logs-dir`.

- [ ] **Step 4: Run the focused tests to verify the contract**

  ```bash
  python3 -m unittest tools.tests.test_agy_worker -v
  ```

  Expected: all wrapper contract tests pass.

- [ ] **Step 5: Verify direct help and no-provider behavior**

  ```bash
  tools/agy-worker --help
  tools/agy-worker run --input /does/not/exist --worker-command /does/not/exist; test $? -ne 0
  ```

- [ ] **Step 6: Commit**

  ```bash
  git add tools/agy-worker tools/tests/test_agy_worker.py
  git commit -m "chore(tools): add explicit agy worker wrapper"
  ```

### Task 3: Enforce PR issue linkage and document the handoff

**Files:**
- Create: `tools/check_pr_issue_link.py`
- Create: `tools/tests/test_check_pr_issue_link.py`
- Create: `.github/pull_request_template.md`
- Create: `.github/workflows/pr-issue-link.yml`

**Interfaces:**
- `python3 tools/check_pr_issue_link.py --body TEXT` validates at least one exact `Closes #<positive-number>` reference.
- `python3 tools/check_pr_issue_link.py --event EVENT.json` reads `pull_request.body` from a GitHub event payload.
- `.github/workflows/pr-issue-link.yml` runs the validator from the pull request's trusted base revision and is intended to be required by branch protection.

- [ ] **Step 1: Write failing tests**

  Cover a valid close keyword, case-insensitive `closes`, missing number, zero/negative number, unrelated issue references, and event JSON input.

- [ ] **Step 2: Run the focused tests to verify the initial failure**

  ```bash
  python3 -m unittest tools.tests.test_check_pr_issue_link -v
  ```

  Expected: FAIL because the validator does not exist yet.

- [ ] **Step 3: Implement the validator**

  Parse exactly one body/event source, use a documented regular expression, emit an actionable error, and return non-zero for invalid input.

- [ ] **Step 4: Add the PR template**

  Include an explicit `Closes #<issue-number>` placeholder, Issue/Project status checklist, verification log, and scope/configuration impact fields.

- [ ] **Step 5: Add the PR workflow gate**

  Run `python3 tools/check_pr_issue_link.py --event "$GITHUB_EVENT_PATH"` from the base SHA on `opened`, `synchronize`, `reopened`, and `ready_for_review` events with read-only contents permission. Require the resulting `Require Closes issue reference` check in repository branch protection.

- [ ] **Step 6: Run tests and manual checks**

  ```bash
  python3 -m unittest tools.tests.test_check_pr_issue_link -v
  python3 tools/check_pr_issue_link.py --body "Closes #106"
  ! python3 tools/check_pr_issue_link.py --body "Refs #106"
  ```

- [ ] **Step 7: Commit**

  ```bash
  git add tools/check_pr_issue_link.py tools/tests/test_check_pr_issue_link.py .github/pull_request_template.md
  git commit -m "chore(process): require issue closure in pull requests"
  ```

### Task 4: Independent verification, issue log, and pull request

**Files:**
- Review: all changed files from Tasks 1–3

- [ ] **Step 1: Inspect the complete diff**

  ```bash
  git diff origin/master...HEAD --check
  git diff --stat origin/master...HEAD
  git diff origin/master...HEAD
  ```

- [ ] **Step 2: Run the complete tooling checks**

  ```bash
  python3 -m unittest discover -s tools/tests -p 'test_*.py' -v
  ```

- [ ] **Step 3: Log implementation and verification on Issue #106**

  Record changed files, commands and results, review findings/fixes, and any unverified provider-specific behavior in an issue comment.

- [ ] **Step 4: Move the Project item to `In review`**

  Set the Issue #106 Project item to the exact `In review` status when the PR is opened or review is requested.

- [ ] **Step 5: Open the PR**

  Use a Conventional Commit title, include the verification summary, and include `Closes #106` in the body.

- [ ] **Step 6: Re-check the Project and issue links**

  Confirm the PR is linked to Issue #106, the Project item is `In review`, and the issue contains the final implementation log.
