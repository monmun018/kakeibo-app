# Backend Architecture Contract Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Establish an area-aware backend architecture contract and enforce the highest-value module boundaries without changing runtime API or database schema.

**Architecture:** Keep the Spring Boot modular monolith and apply practical DDD by area. Document target ownership and consistency contracts, add a checklist for area classification, and extend ArchUnit with rules for context cycles and ledger domain isolation. Do not introduce Hexagonal as a global template or add ports that only forward persistence calls. Mark overlapping architecture documents as current, target, or historical reference.

**Tech Stack:** Java 25, Spring Boot 4, Gradle, ArchUnit, Markdown documentation.

**Spec:** `docs/20_engineering/architecture/backend-long-term-design.md`

## Global Constraints

- Do not change public HTTP contracts or database schema in this phase.
- Apply DDD/CQRS according to each area’s complexity; do not create empty layers or ports for symmetry.
- Keep financial write-path and concurrency hardening as follow-up runtime work requiring PostgreSQL integration tests.
- Architecture checks must protect ownership/dependency invariants, not folder naming or Hexagonal shape alone.
- Follow the repository’s Vietnamese documentation and Conventional Commit rules.

### Task 1: Publish the architecture contract and area checklist

**Files:**
- Create: `docs/20_engineering/architecture/backend-long-term-design.md`
- Create: `docs/40_standards/backend/architecture-change-checklist.md`
- Modify: `docs/20_engineering/README.md`
- Modify: `docs/40_standards/README.md`
- Modify: `docs/00_overview/document-map.md`

- [x] **Step 1: Write the target decisions and the “Khu vực” checklist.**

- [x] **Step 2: Link both documents from the engineering and standards indexes.**

- [x] **Step 3: Check every local Markdown link and scan for TODO/TBD placeholders.**

Run:

```bash
python3 - <<'PY'
from pathlib import Path
import re
paths = [
    Path("docs/20_engineering/architecture/backend-long-term-design.md"),
    Path("docs/40_standards/backend/architecture-change-checklist.md"),
]
for path in paths:
    text = path.read_text()
    assert not re.search(r"\b(?:TODO|TBD)\b", text), path
print("markdown placeholder check passed")
PY
```

### Task 2: Add area-oriented ArchUnit guardrails

**Files:**
- Modify: `backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java`

**Interfaces:**
- Produces executable rules for context cycle freedom and ledger domain isolation.

- [x] **Step 1: Add the context cycle rule.**

```java
@ArchTest
static final ArchRule context_slices_are_free_of_cycles =
    slices().matching("kakeibo.contexts.(*)..").should().beFreeOfCycles();
```

- [x] **Step 2: Add explicit ledger domain boundary rules.**

The transaction domain must not depend on account, category, budget, reporting, receipt, imports, or identity domains. Account domain must not depend on transaction, category, or budget domains. Keep these rules scoped to existing packages so they protect actual boundaries without requiring empty packages.

- [x] **Step 3: Run only the architecture test and inspect every violation.**

Run: `./gradlew test --tests kakeibo.architecture.ArchitectureRulesTest`

Expected: `BUILD SUCCESSFUL`, with no rule violation. If a rule fails because current code intentionally crosses a boundary, revise the rule or document the exported contract; do not add a blanket ignore.

### Task 3: Mark overlapping documents by authority

**Files:**
- Modify: `docs/20_engineering/architecture/current-backend-architecture.md`
- Modify: `docs/20_engineering/architecture/backend-modular-monolith-architecture.md`
- Modify: `docs/20_engineering/backend/backend-package-and-context-map.md`
- Modify: `docs/20_engineering/backend/ledger-and-transactions-design.md`

- [x] **Step 1: Add a visible status to each document.**

Use `current` for the code snapshot, `target` for the long-term contract, and `historical/reference` for documents that retain rationale but must not be used as implementation authority.

- [x] **Step 2: Remove conflicting canonical claims and point readers to the current/target documents.**

- [x] **Step 3: Update document map and internal links so readers do not discover a superseded package tree as the default.**

### Task 4: Validate the phase and prepare the PR

**Files:**
- No runtime source or migration files.

- [x] **Step 1: Run formatting and the complete backend test suite.**

Run: `./gradlew spotlessCheck test`

Expected: `BUILD SUCCESSFUL` with zero test failures.

- [x] **Step 2: Review the diff for scope.**

Run: `git diff --check` and `git diff --stat`. Confirm no API/schema changes and no unrelated generated files are included.

- [x] **Step 3: Commit the phase with a Conventional Commit message.**

```bash
git add docs backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java
git commit -m "refactor(backend): establish area-aware architecture contract"
```

- [ ] **Step 4: Push the branch and create a PR linked to issue #146.**

PR body must state that this is phase 1, list validation commands, and leave runtime balance/locking and package migration as follow-up work.
