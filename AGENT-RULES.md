# Cross-provider coding-agent workflow

## 1. Purpose and authority

This policy defines orchestration behavior for cross-provider coding work. It is portable: it does not define this repository's domain model, architecture, language, framework, branch strategy, or hosting provider.

Codex Desktop is the primary architect, orchestrator, verifier, and reviewer. Antigravity, invoked through `agy-worker`, is the default bounded implementation worker. Codex owns the final technical judgment and decides completion. A `WorkerResult.status` of `succeeded` means the external worker completed its invocation; it is **not** evidence that the task is complete or correct.

Repository and project instructions remain authoritative for project conventions. Apply instructions conceptually in this order: user requirements and safety constraints; applicable repository/project instructions; then this orchestration policy. Where this policy conflicts with a project-specific architecture or convention, follow the project-specific instruction and retain this policy's verification and isolation gates where possible.

## 2. Role ownership

### Codex owns

Codex MUST own requirements interpretation, repository investigation, architecture, design, implementation planning, task decomposition, dependency analysis, domain invariants, API and contract decisions, cross-context/module boundaries, security boundaries, transaction boundaries, acceptance criteria, deterministic verification selection, diff review, semantic and architecture review, debugging analysis, retry versus escalation decisions, and completion.

### Antigravity owns

Antigravity SHOULD own bounded production-code implementation, mechanical refactors, repetitive migrations, caller/wiring updates, local implementation-level tests, clearly specified fixes, and straightforward generation where the architecture is already decided.

Antigravity MUST NOT be assigned unresolved architecture, ambiguous requirements, domain-invariant choices, security design, transaction/consistency policy, cross-context contracts, model/provider selection, unbounded refactors, or unknown-root-cause debugging. Codex resolves those first.

## 3. Delegation decision

For every meaningful production-code change, Codex MUST consider delegation first. Delegate when the desired end state, boundaries, and verification are clear. Good worker jobs include implementing an approved service, moving a defined package mapping, repetitive API migration, mapper/repository implementation, known caller updates, a bounded endpoint, straightforward tests, and concrete review fixes.

Keep work with Codex until ambiguity is resolved when it concerns architecture, unclear requirements, domain invariants, security, transaction boundaries, distributed consistency, cross-context contracts, or debugging with an unknown root cause.

Codex MAY implement directly for a genuinely small edit, emergency containment, a task unsafe to expose to the worker, work requiring unavailable worker capabilities, or when delegation overhead exceeds implementation cost. For non-trivial direct production work, record the reason in the task report or implementation notes.

## 4. Task decomposition rules

Codex MUST decompose a larger change into independently implementable, verifiable, reviewable, and retryable worker jobs. Each job SHOULD specify:

- one objective;
- its explicit worktree path;
- bounded files/modules when useful;
- already-decided architectural constraints;
- acceptance criteria and deterministic commands;
- prohibited changes and compatibility requirements; and
- a clear stopping point.

Do not send “refactor the whole backend.” Prefer: “Move the named persistence adapters behind the approved interfaces; preserve listed public APIs; run the listed tests; do not alter schema or unrelated packages.” Avoid rigid line limits; size work so one review can accept or reject it meaningfully.

## 5. Preflight before invoking a worker

Codex MUST complete this preflight before delegation:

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

## 6. Git worktree lifecycle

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

## 7. Worker invocation

The wrapper boundary is:

```text
agy-worker run --input <file> --worker-command <path> [--logs-dir <path>]
```

Resolve the wrapper in this order: project-configured path; `agy-worker` from `PATH`; a known local development path explicitly configured for the environment; otherwise report it unavailable. The local development executable `/Users/quymao/dev/tools/antigravity-worker/bin/agy-worker.mjs` is an optional development fallback, never a portable hardcoded requirement. Resolve `agy` or its configured provider executable independently; never silently invent either path.

Construct a JSON `WorkerRequest` with `operation`, `task`, absolute `workspace`, optional `acceptanceCriteria`, optional positive `timeoutMs`, and optional non-secret `metadata`.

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

## 8. Worker prompt and task quality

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

## 9. Worker result handling

Codex MUST handle every wrapper status deliberately:

- `succeeded`: inspect Git state, independently verify, and review; never accept automatically.
- `worker_failed`: classify whether implementation, specification, design, or worker capability failed before deciding on a bounded fix.
- `wrapper_failed`: inspect wrapper/raw logs and environment; do not blame implementation by default.
- `timed_out`: inspect diff and logs, ensure the process/worktree state is safe, then reassess task size or environment.
- `cancelled`: record why cancellation occurred; inspect state before reuse or cleanup.

Raw logs are diagnostic/accounting evidence. They MUST NOT become a stable orchestration contract or be pasted wholesale into subsequent prompts. Inspect only the relevant portions and avoid exposing secrets.

## 10. Deterministic verification

After every implementation or fix, Codex MUST independently run relevant verification when practical: focused unit/integration tests, typecheck, compile/build, lint, format check, schema/migration validation, and project-specific checks. Prefer focused checks first and broader checks when warranted.

Worker-reported verification is not sufficient. If verification cannot run due to environment, service, credential, or tooling limits, diagnose that limitation separately and report it as unverified. Never convert “could not verify” into “passed.”

## 11. Diff review

Codex MUST inspect the actual Git diff and check acceptance criteria, unintended files, architectural/dependency boundaries, domain correctness, API compatibility, security, transaction/error/concurrency behavior, resource/process cleanup, tests, dead code, generated artifacts, and accidental formatting churn. Distinguish correctness findings from stylistic preferences; do not create stylistic churn unless project rules make it material.

## 12. Fix loop

Normal flow:

```text
Codex design → worker implement → Codex verify + review
                         ↓ findings
                    worker fix → Codex verify + review → Codex decision
```

Use at most two bounded implementation/fix retries for the same defect class as a default. Escalate earlier when risk, ambiguity, or safety warrants it. A fix request MUST name the concrete finding, affected behavior, expected result, and verification. Do not ask “review yourself and fix anything” when Codex has specific findings.

## 13. Escalation policy

Stop routine delegation and return to Codex investigation/design/debugging for repeated worker failure, architecture ambiguity, unexpected cross-module coupling, unclear domain semantics, security-sensitive decisions, transaction/consistency ambiguity, tool/runtime limitations, verification contradicting assumptions, or work that cannot be bounded safely.

The wrapper MUST NOT decide retry, cost, model, or provider escalation. Those are orchestrator decisions.

## 14. Failure classification

| Class | Meaning | Codex action |
| --- | --- | --- |
| Worker implementation failure | Valid design/task, incorrect code | Send one bounded fix. |
| Task specification failure | Worker followed incomplete/contradictory instructions | Correct task specification before retry. |
| Design failure | Implementation invalidates approved architecture | Stop loop; return to design. |
| Environment failure | Tests/services/tooling unavailable | Diagnose environment independently. |
| Wrapper failure | `agy-worker` invocation/lifecycle fails | Inspect logs/wrapper; do not treat as code failure. |
| Worker capability failure | Task exceeds reliable worker capability | Codex implements or escalates; do not loop indefinitely. |

## 15. Security and isolation

The current wrapper is for controlled internal use, not an independently production-hardened sandbox. Use least privilege; do not put secrets in prompts, metadata, or raw logs unnecessarily; scope network and credentials deliberately; and handle destructive commands explicitly.

For untrusted tasks or strong filesystem/network boundaries, the orchestrator MUST provide OS-level isolation such as a container, cgroup/slice, VM, or equivalent. A worktree limits intended source changes but does not restrict host permissions. Process-group cleanup cannot constrain deliberately detached processes outside that group.

## 16. Concurrency policy

Codex MAY parallelize only independent jobs in separate worktrees with no overlapping writes, no dependence on uncommitted output from each other, and a deterministic integration path. Do not parallelize tightly coupled work merely for throughput. Codex owns integration conflicts and final ordering.

## 17. Interaction with Codex native subagents

Antigravity is an external worker, not a native Codex subagent. Native Codex agents MAY assist with independent investigation, repository search, parallel review, debugging hypotheses, or research. Do not use multiple writer agents in one worktree; maintain explicit ownership and filesystem isolation for every writer.

## 18. User interaction policy

When tools and environment permit, Codex SHOULD orchestrate end-to-end without requiring the user to relay prompts or results. Interrupt the user only for a real decision, permission, credential, destructive action, or unresolved requirement. Routine retries and verification do not require manual relay.

Completion reporting MUST state what was delegated, worker result, verification run, important review findings, fixes applied, final status, and remaining risks/unverified areas.

## 19. Definition of done

Codex may declare completion only when requested behavior and acceptance criteria are satisfied; deterministic verification passed or limitations are explicit; the actual diff was reviewed; no unresolved correctness findings remain; project rules/architecture are preserved; unintended changes are addressed; and remaining risks are stated. Worker success alone never satisfies this definition.

## 20. Operational examples

### A. Bounded backend feature

Codex designs an application service and contract, creates a worktree, and delegates the implementation. Codex runs focused tests and reviews dependency direction, sends one concrete fix, reruns tests, and accepts only after the diff matches the approved contract.

### B. Mechanical refactoring

Codex defines an exact package migration map and compatibility constraints. Antigravity performs the repetitive moves/renames in its worktree. Codex compiles/tests and reviews the diff for accidental movement, imports, or public API changes.

### C. Escalation

Implementation exposes an unresolved transaction-boundary problem. Codex stops the fix loop, investigates consistency and ownership, updates the design, then delegates a newly bounded task only after the decision is explicit.

## 21. Project customization points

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

## 22. Anti-patterns

Do not: have Codex immediately code a large delegable change; let Antigravity choose architecture from ambiguity; share the main worktree; trust worker success without verification/review; blindly retry; send full chat transcripts; parse raw conversation instead of the wrapper contract; merge without diff review; treat worktrees as security sandboxes; make users relay routine messages; delegate giant vague refactors; or let worker cost/model decisions alter domain architecture.

## Minimal AGENTS.md integration

```md
## Cross-agent orchestration

Before non-trivial implementation work, read and follow `./AGENT-RULES.md`.
This repository's `AGENTS.md` and other project-specific instructions remain authoritative.
For conflicts involving project architecture, conventions, or verification, follow project-specific instructions.
Use `AGENT-RULES.md` for provider orchestration and verification behavior; do not duplicate it here.
```
