# Cross-provider coding-agent workflow

## 1. Purpose and authority

This policy defines orchestration behavior for cross-provider coding work. It is portable: it does not define this repository's domain model, architecture, language, framework, branch strategy, or hosting provider.

For this repository, the GitHub Issue and its Kakeibo Project item are the workflow source of truth. The Issue records scope, decisions, progress, verification, and risks; the Project status records the lifecycle state. Codex Desktop is the primary architect, orchestrator, verifier, and reviewer. Antigravity, invoked through `tools/agy-worker`, is an optional bounded implementation path; Codex may implement directly or use native skills when that is the clearest or safest route. Codex owns the final technical judgment and decides completion. A `WorkerResult.status` of `succeeded` means the external worker completed its invocation; it is **not** evidence that the task is complete or correct.

Repository and project instructions remain authoritative for project conventions. Apply instructions conceptually in this order: user requirements and safety constraints; applicable repository/project instructions; then this orchestration policy. Where this policy conflicts with a project-specific architecture or convention, follow the project-specific instruction and retain this policy's verification and isolation gates where possible.

## 2. Issue and Project lifecycle

Every non-trivial change follows this lifecycle, with the Issue and Kakeibo Project kept synchronized:

1. Select or create the GitHub Issue that defines the work. Confirm its acceptance criteria, prohibited changes, and verification commands.
2. Add the Issue to the Kakeibo Project and set the item to `In progress` before implementation begins.
3. Implement in the approved isolated worktree, either directly in Codex, with native skills, or through the optional bounded worker path.
4. Record meaningful progress on the Issue. At minimum, each progress comment includes `Status`, `Changes`, `Verification`, and `Risks/Blockers` (use `None` when there are none).
5. Prepare and open a pull request that references the Issue with the exact closing syntax `Closes #<issue-number>`; when the PR is opened or review is requested, set the Project item to `In review`.
6. After merge, confirm the Issue is closed by the pull request and set the Project item to `Done` (or the repository's equivalent completed status). If the Issue did not close automatically, close it after confirming the merged result.

Every workflow milestone and every material change must be logged on the corresponding GitHub Issue, including status transitions, implementation progress, verification, review findings, fixes, blockers, and merge/closure confirmation. Issue #106 is the current record for this workflow. At minimum, each such Issue comment includes `Status`, `Changes`, `Verification`, and `Risks/Blockers` (use `None` when there are none). The Project status must not be used as a substitute for Issue detail, and chat or worker output must not become a competing source of truth. When implementation is blocked, document the blocker in the Issue and leave the Project item in the status that accurately reflects the work.

## 3. Role ownership

### Codex owns

Codex MUST own requirements interpretation, repository investigation, architecture, design, implementation planning, task decomposition, dependency analysis, domain invariants, API and contract decisions, cross-context/module boundaries, security boundaries, transaction boundaries, acceptance criteria, deterministic verification selection, diff review, semantic and architecture review, debugging analysis, retry versus escalation decisions, and completion.

### Optional worker owns

When selected, the external worker SHOULD own bounded production-code implementation, mechanical refactors, repetitive migrations, caller/wiring updates, local implementation-level tests, clearly specified fixes, and straightforward generation where the architecture is already decided.

The optional worker MUST NOT be assigned unresolved architecture, ambiguous requirements, domain-invariant choices, security design, transaction/consistency policy, cross-context contracts, model/provider selection, unbounded refactors, or unknown-root-cause debugging. Codex resolves those first.

## 4. Delegation decision

For every meaningful production-code change, Codex MUST choose an explicit implementation path: direct Codex work, a native skill, or the optional worker. Use the worker when the desired end state, boundaries, and verification are clear and delegation provides useful leverage. Good bounded jobs include implementing an approved service, moving a defined package mapping, repetitive API migration, mapper/repository implementation, known caller updates, a bounded endpoint, straightforward tests, and concrete review fixes.

Keep work with Codex until ambiguity is resolved when it concerns architecture, unclear requirements, domain invariants, security, transaction boundaries, distributed consistency, cross-context contracts, or debugging with an unknown root cause.

Codex MAY implement directly for any task whose ownership, risk, or size makes that appropriate, including a genuinely small edit, emergency containment, a task unsafe to expose to the worker, work requiring unavailable worker capabilities, or when delegation overhead exceeds implementation cost. Native skills are also valid when they fit the task. For non-trivial direct production work, record the reason in the Issue comment or task report.

## 5. Task decomposition rules

When the optional worker path is selected, Codex MUST decompose a larger change into independently implementable, verifiable, reviewable, and retryable worker jobs. Each job SHOULD specify:

- one objective;
- its explicit worktree path;
- bounded files/modules when useful;
- already-decided architectural constraints;
- acceptance criteria and deterministic commands;
- prohibited changes and compatibility requirements; and
- a clear stopping point.

Do not send “refactor the whole backend.” Prefer: “Move the named persistence adapters behind the approved interfaces; preserve listed public APIs; run the listed tests; do not alter schema or unrelated packages.” Avoid rigid line limits; size work so one review can accept or reject it meaningfully.

## 6. Preflight before using the optional worker

Codex MUST complete this preflight before using the optional worker:

- inspect applicable project instructions and current repository state (`git status`);
- record branch and baseline commit;
- avoid unrelated dirty changes unless deliberately isolated;
- identify relevant build, test, lint, format, migration, and service checks;
- confirm acceptance criteria and prohibited paths;
- resolve architectural ambiguity before implementation;
- check secret, network, external-service, and destructive-operation needs;
- determine whether OS-level isolation is required;
- resolve the worker executable without inventing a path; and
- verify both `agy-worker` and the Antigravity CLI are available.

If a preflight item fails, Codex MUST diagnose or obtain the needed decision before invoking a worker. Do not use worker execution to discover basic task requirements.

## 7. Git worktree lifecycle

Writer agents MUST use a dedicated disposable Git worktree. Codex and Antigravity MUST NEVER concurrently write the same worktree.

1. Record the current branch and baseline commit.
2. Create a collision-safe temporary branch/worktree, for example:

   ```sh
   git worktree add ../worktrees/worker-<topic>-<unique-id> -b worker-<topic>-<unique-id> <baseline>
   ```

3. Confirm it is clean: `git -C <worktree> status --short`.
4. Pass only this absolute worktree path to the worker.
5. While Antigravity writes, Codex performs read-only investigation/review elsewhere; it does not edit that worktree.
6. On worker exit, inspect `git -C <worktree> status --short` and `git -C <worktree> diff --stat` / `diff`.
7. Run verification and review the actual diff.
8. Integrate only after Codex accepts the result.
9. Preserve the worktree for follow-up fixes or remove it when safely complete.

Worker-reported `filesChanged` is advisory. Git is the source of truth for resulting changes. Git worktree isolation is not a security sandbox.

## 8. Repository worker wrapper contract

The repository wrapper boundary is:

```text
tools/agy-worker run --input <request-file> --worker-command <provider-command> --logs-dir <logs-directory>
```

Use this Bash wrapper only when the optional worker path is selected; Bash and Python 3 are runtime prerequisites. The request file, provider command, absolute workspace, and logs directory are explicit operational paths for every worker run; `--logs-dir` is required and must not be omitted. Resolve the wrapper in this order: the repository's `tools/agy-worker`; a project-configured path; `agy-worker` from `PATH`; or a known local development path explicitly configured for the environment. The local development executable `$HOME/dev/tools/antigravity-worker/bin/agy-worker.mjs` is an optional development fallback, never a portable hardcoded requirement. Resolve `agy` or its configured provider executable independently; never silently invent either path. If the wrapper or provider command is missing, report the environment limitation in the Issue and task report; do not treat it as an implementation failure and do not silently switch to an undocumented command.

Repository files, request metadata, provider command arguments, and logs must not contain secrets. Do not place tokens, passwords, private keys, credentials, or other secret material in any of those surfaces; use the configured environment or secret store instead.

The wrapper accepts a JSON `WorkerRequest` through the explicit request file and is the integration boundary for worker execution. Its stable request fields are `operation`, a required non-empty string `task`, absolute `workspace`, optional `acceptanceCriteria`, optional positive `timeoutMs`, and optional non-secret `metadata`; metadata remains subject to the prohibition above. When `timeoutMs` is present, the wrapper terminates the provider process group at that deadline, verifies no group member survives cleanup, and returns exit code `124`. If the wrapper receives `SIGTERM` or `SIGINT`, it forwards the original cancellation signal to the captured provider process group, verifies cleanup, reaps the provider, and exits non-zero. Raw provider output and logs are diagnostic only.

The repository check `.github/workflows/pr-issue-link.yml` validates the pull request event body in the workflow itself, including on body edits, so the gate works even before the local helper script exists on the base revision. The equivalent `tools/check_pr_issue_link.py` command remains available for local checks. Repository settings SHOULD require its `Require Closes issue reference` check before merge so the PR template is backed by an enforceable gate.

Construct a JSON `WorkerRequest` with `operation`, `task`, absolute `workspace`, optional `acceptanceCriteria`, optional positive `timeoutMs`, and optional non-secret `metadata`. Pass the provider executable as the explicit `--worker-command` value and a dedicated explicit logs directory as the required `--logs-dir` value.

```json
{
  "operation": "implement",
  "task": "Implement the approved service behavior in the named module.",
  "workspace": "/absolute/path/to/disposable-worktree",
  "acceptanceCriteria": ["focused tests pass", "public API remains compatible"],
  "timeoutMs": 900000,
  "metadata": { "change": "feature-123" }
}
```

Use `fix` for concrete findings and `review` only when the configured worker contract supports a bounded review task. The wrapper contract—not raw Antigravity output—is the integration boundary. Do not depend on undocumented provider formats.

## 9. Worker prompt and task quality

Every worker task MUST give enough context to complete independently: objective, relevant design decisions, scope, worktree, acceptance criteria, deterministic tests, prohibited changes, compatibility requirements, and stopping point. Send a compact specification, not unnecessary chat history. Do not implicitly ask the worker to make unresolved architecture decisions.

Example fix request:

```json
{
  "operation": "fix",
  "task": "Fix the reviewed null-handling defect in <module>. Preserve the approved API. Do not alter unrelated formatting.",
  "workspace": "/absolute/path/to/disposable-worktree",
  "acceptanceCriteria": ["<focused-command> passes", "error contract remains unchanged"],
  "metadata": { "finding": "<concise-review-finding>" }
}
```

## 10. Worker result handling

Codex MUST handle every wrapper status deliberately:

- `succeeded`: inspect Git state, independently verify, and review; never accept automatically.
- `worker_failed`: classify whether implementation, specification, design, or worker capability failed before deciding on a bounded fix.
- `wrapper_failed`: inspect wrapper/raw logs and environment; do not blame implementation by default.
- `timed_out`: inspect diff and logs, ensure the process/worktree state is safe, then reassess task size or environment.
- `cancelled`: record why cancellation occurred; inspect state before reuse or cleanup.

Raw logs are diagnostic/accounting evidence. They MUST NOT become a stable orchestration contract or be pasted wholesale into subsequent prompts. Inspect only the relevant portions and avoid exposing secrets.

## 11. Deterministic verification

After every implementation or fix, Codex MUST independently run relevant verification when practical: focused unit/integration tests, typecheck, compile/build, lint, format check, schema/migration validation, and project-specific checks. Prefer focused checks first and broader checks when warranted.

Worker-reported verification is not sufficient. If verification cannot run due to environment, service, credential, or tooling limits, diagnose that limitation separately and report it as unverified. Never convert “could not verify” into “passed.”

## 12. Diff review

Codex MUST inspect the actual Git diff and check acceptance criteria, unintended files, architectural/dependency boundaries, domain correctness, API compatibility, security, transaction/error/concurrency behavior, resource/process cleanup, tests, dead code, generated artifacts, and accidental formatting churn. Distinguish correctness findings from stylistic preferences; do not create stylistic churn unless project rules make it material.

## 13. Fix loop

Normal flow:

```text
Codex design → worker implement → Codex verify + review
                         ↓ findings
                    worker fix → Codex verify + review → Codex decision
```

Use at most two bounded implementation/fix retries for the same defect class as a default. Escalate earlier when risk, ambiguity, or safety warrants it. A fix request MUST name the concrete finding, affected behavior, expected result, and verification. Do not ask “review yourself and fix anything” when Codex has specific findings.

## 14. Escalation policy

Stop routine delegation and return to Codex investigation/design/debugging for repeated worker failure, architecture ambiguity, unexpected cross-module coupling, unclear domain semantics, security-sensitive decisions, transaction/consistency ambiguity, tool/runtime limitations, verification contradicting assumptions, or work that cannot be bounded safely.

The wrapper MUST NOT decide retry, cost, model, or provider escalation. Those are orchestrator decisions.

## 15. Failure classification

| Class | Meaning | Codex action |
| --- | --- | --- |
| Worker implementation failure | Valid design/task, incorrect code | Send one bounded fix. |
| Task specification failure | Worker followed incomplete/contradictory instructions | Correct task specification before retry. |
| Design failure | Implementation invalidates approved architecture | Stop loop; return to design. |
| Environment failure | Tests/services/tooling unavailable | Diagnose environment independently. |
| Wrapper failure | `agy-worker` invocation/lifecycle fails | Inspect logs/wrapper; do not treat as code failure. |
| Worker capability failure | Task exceeds reliable worker capability | Codex implements or escalates; do not loop indefinitely. |

## 16. Security and isolation

The current wrapper is for controlled internal use, not an independently production-hardened sandbox. Use least privilege; never put secrets in prompts, metadata, provider output, or raw logs; scope network and credentials deliberately; and handle destructive commands explicitly.

For untrusted tasks or strong filesystem/network boundaries, the orchestrator MUST provide OS-level isolation such as a container, cgroup/slice, VM, or equivalent. A worktree limits intended source changes but does not restrict host permissions. Process-group cleanup cannot constrain deliberately detached processes outside that group.

## 17. Concurrency policy

Codex MAY parallelize only independent jobs in separate worktrees with no overlapping writes, no dependence on uncommitted output from each other, and a deterministic integration path. Do not parallelize tightly coupled work merely for throughput. Codex owns integration conflicts and final ordering.

## 18. Interaction with Codex native subagents

Antigravity is an external worker, not a native Codex subagent. Native Codex agents MAY assist with independent investigation, repository search, parallel review, debugging hypotheses, or research. Do not use multiple writer agents in one worktree; maintain explicit ownership and filesystem isolation for every writer.

## 19. User interaction policy

When tools and environment permit, Codex SHOULD orchestrate end-to-end without requiring the user to relay prompts or results. Interrupt the user only for a real decision, permission, credential, destructive action, or unresolved requirement. Routine retries and verification do not require manual relay.

Completion reporting MUST state what was delegated, worker result, verification run, important review findings, fixes applied, final status, and remaining risks/unverified areas.

## 20. Definition of done

Codex may declare completion only when requested behavior and acceptance criteria are satisfied; deterministic verification passed or limitations are explicit; the actual diff was reviewed; no unresolved correctness findings remain; project rules/architecture are preserved; unintended changes are addressed; and remaining risks are stated. Worker success alone never satisfies this definition.

## 21. Operational examples

### A. Bounded backend feature

Codex designs an application service and contract, creates a worktree, and delegates the implementation. Codex runs focused tests and reviews dependency direction, sends one concrete fix, reruns tests, and accepts only after the diff matches the approved contract.

### B. Mechanical refactoring

Codex defines an exact package migration map and compatibility constraints. Antigravity performs the repetitive moves/renames in its worktree. Codex compiles/tests and reviews the diff for accidental movement, imports, or public API changes.

### C. Escalation

Implementation exposes an unresolved transaction-boundary problem. Codex stops the fix loop, investigates consistency and ownership, updates the design, then delegates a newly bounded task only after the decision is explicit.

## 22. Project customization points

Projects MAY define these values near the repository-specific instructions without rewriting this policy:

```text
worker executable/path:
provider command:
default logs directory:
test command(s):
build command:
lint/format command:
worktree parent directory:
prohibited and sensitive paths:
maximum bounded retries:
additional OS/network isolation:
```

Absent a project value, use safe generic defaults: explicit worktree, no invented executable path, minimal needed privileges, and independent verification.

## 23. Anti-patterns

Do not: have Codex immediately code a large delegable change; let Antigravity choose architecture from ambiguity; share the main worktree; trust worker success without verification/review; blindly retry; send full chat transcripts; parse raw conversation instead of the wrapper contract; merge without diff review; treat worktrees as security sandboxes; make users relay routine messages; delegate giant vague refactors; or let worker cost/model decisions alter domain architecture.

## 24. Minimal AGENTS.md integration

```md
## Cross-agent orchestration

Before non-trivial implementation work, read and follow `./AGENT-RULES.md`.
This repository's `AGENTS.md` and other project-specific instructions remain authoritative.
For conflicts involving project architecture, conventions, or verification, follow project-specific instructions.
Use `AGENT-RULES.md` for provider orchestration and verification behavior; do not duplicate it here.
```
