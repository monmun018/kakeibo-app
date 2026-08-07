# Java Javadoc Convention Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the agreed Javadoc convention to `AGENTS.md` and document the production Java types and methods changed by PR #37 without changing runtime behavior.

**Architecture:** The repository rule is advisory and review-enforced; this PR does not introduce Checkstyle. Javadoc describes responsibility, contracts and non-obvious behavior at the owning Hexagonal layer, while `{@inheritDoc}` is allowed for straightforward adapter overrides and generated Lombok accessors remain exempt.

**Tech Stack:** Java 25, Javadoc, Spring Boot 4, Gradle, Spotless, Git diff inventory.

## Global Constraints

- Every class, interface, enum and record must have Javadoc describing its responsibility or owned boundary.
- Every public/protected method and constructor must have Javadoc.
- Package-private/private members require Javadoc when they contain business rules, side effects, transaction/locking behavior, non-obvious mapping or orchestration.
- Javadoc must explain intent, contract and constraints instead of repeating the identifier.
- Use `@param`, `@return` and `@throws` when they help callers understand the contract.
- Straightforward overrides may use `{@inheritDoc}`; Lombok/compiler-generated accessors do not require hand-written declarations.
- Apply the convention only to production Java files added or modified by PR #37.
- Do not add Checkstyle or modify runtime behavior, API, schema or messaging contracts.
- Do not modify tests solely to add Javadoc.

---

### Task 1: Add the repository Javadoc rule

**Files:**
- Modify: `AGENTS.md`

**Interfaces:**
- Consumes: the convention approved in `docs/superpowers/specs/2026-08-07-java-javadoc-convention-design.md`.
- Produces: the project-wide review rule under `Coding Style & Naming Conventions`.

- [ ] **Step 1: Add the Java Javadoc convention**

Add one Java-specific rule stating the type/public-member requirement, the conditional internal-member requirement, meaningful-content expectation, tag guidance, `{@inheritDoc}` allowance and Lombok-generated accessor exemption.

- [ ] **Step 2: Review the wording against the approved spec**

Run:

```bash
rg -n -A8 -B2 "Javadoc" AGENTS.md
```

Expected: all Global Constraints above are represented without introducing Checkstyle enforcement.

- [ ] **Step 3: Commit the repository rule**

```bash
git add AGENTS.md
git commit -m "docs(repo): require meaningful Java Javadocs"
```

---

### Task 2: Document Receipt application contracts and domain models

**Files:**
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptOcrApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptProcessingException.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptConfigurationPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptConfirmationStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptDraftStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptEventOutboxPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptJobStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptMetricsPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptObjectStoragePort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptOcrPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptPreviewTokenPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptSessionStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptTextParserPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/ReceiptOcrStates.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptConfirmRequest.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptDraft.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptDraftCorrection.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptProcessingJob.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptSession.java`

**Interfaces:**
- Consumes: the existing public application façade, nested command/query/result records, capability ports and framework-free receipt state models.
- Produces: caller-oriented documentation for synchronous Receipt contracts and application-owned Hexagonal boundaries.

- [ ] **Step 1: Document every top-level and nested type**

Describe ownership and semantics for the façade, exception, ports, nested records/handle interfaces, state constants holder and domain models. Explicitly distinguish application contracts from infrastructure implementations.

- [ ] **Step 2: Document every public/protected declared member**

Add contract-focused Javadoc to façade operations, port methods, explicit model constructors/factories and explicit public state operations. Include `@param`, `@return` and `@throws` only where meaningful.

- [ ] **Step 3: Document non-obvious internal behavior**

Document private/package-private hashing, validation, state transition or mapping helpers only where their business constraint cannot be inferred safely from the signature.

- [ ] **Step 4: Compile the documented contracts**

Run:

```bash
cd backend
./gradlew compileJava
```

Expected: `BUILD SUCCESSFUL`; Javadoc syntax does not break compilation.

- [ ] **Step 5: Commit application/domain Javadocs**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/application backend/src/main/java/kakeibo/contexts/receipt/domain
git commit -m "docs(receipt): document application and domain contracts"
```

---

### Task 3: Document Receipt workflows

**Files:**
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/CleanupRawPayloadsUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ConfirmDraftUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/FailTimedOutJobsUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/GetDraftUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/GetPreviewUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/GetReceiptUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ListReceiptsUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ProcessQueuedJobUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ReceiptOcrUseCaseSupport.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/RegisterUploadUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/RetryReceiptUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/UpdateDraftUseCase.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/UploadBinaryUseCase.java`

**Interfaces:**
- Consumes: application commands/queries, receipt domain models and application capability ports.
- Produces: documentation for transaction boundaries, locking/idempotency, OCR orchestration, cleanup, retry and query behavior.

- [ ] **Step 1: Document use-case responsibilities**

Add class Javadoc explaining the single workflow owned by each use case and whether it is a command, query, maintenance flow or asynchronous job handler.

- [ ] **Step 2: Document public/protected entry points**

Document input contract, output and meaningful failure conditions for each `execute`/workflow entry point. Describe transaction, idempotency or locking guarantees where present.

- [ ] **Step 3: Document non-obvious support helpers**

For `ReceiptOcrUseCaseSupport`, document business validation, content sniffing, outbox append, preview construction, state/error transitions, hashing, cursor encoding and mapping helpers. Skip trivial field accessors unless their returned port has a constraint that is not obvious.

- [ ] **Step 4: Compile and format the workflow changes**

Run:

```bash
cd backend
./gradlew spotlessApply compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit workflow Javadocs**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/application/workflow
git commit -m "docs(receipt): document application workflows"
```

---

### Task 4: Document Receipt infrastructure adapters

**Files:**
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/llm/GeminiReceiptTextParser.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/llm/HeuristicReceiptTextParser.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/llm/ReceiptTextParser.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/observability/ReceiptOcrMetrics.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/LocalOcrProcessor.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/OcrProcessor.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/ReceiptConfigurationAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/ReceiptObjectStorage.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/ReceiptPreviewTokenAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/RemoteImageOcrAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptConfirmationStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptDraftStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptJobStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptSessionStore.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/ReceiptPersistenceMapper.java`

**Interfaces:**
- Consumes: application-owned ports and infrastructure dependencies such as Spring Data, OCR services, JWT, Micrometer and the platform outbox.
- Produces: adapter Javadocs that explain capability implementation, mapping, persistence/locking semantics and external side effects.

- [ ] **Step 1: Document adapter classes and nested types**

Explain which application port each adapter implements and the concrete technology or policy it hides.

- [ ] **Step 2: Document public/protected methods**

Use meaningful descriptions or `{@inheritDoc}` for straightforward port implementations. Add explicit notes for persistence locking, durable outbox append, content storage, token claims, external OCR/parser calls and metrics lifecycle.

- [ ] **Step 3: Document non-obvious internal methods**

Document JSON serialization, entity/model relationship reconstruction, Micrometer handle unwrapping, normalization and external-response mapping when behavior or failure handling is not self-evident.

- [ ] **Step 4: Compile and format the adapter changes**

Run:

```bash
cd backend
./gradlew spotlessApply compileJava
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit infrastructure Javadocs**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/infrastructure
git commit -m "docs(receipt): document infrastructure adapters"
```

---

### Task 5: Audit scope and verify PR #37

**Files:**
- Verify: `AGENTS.md`
- Verify: all production Java files listed in Tasks 2–4
- Verify: `docs/superpowers/specs/2026-08-07-java-javadoc-convention-design.md`
- Verify: `docs/superpowers/plans/2026-08-07-java-javadoc-convention.md`

**Interfaces:**
- Consumes: the completed Javadoc additions.
- Produces: a clean branch and updated remote PR #37.

- [ ] **Step 1: Confirm only intended production Java scope was changed**

Run:

```bash
git diff --name-only origin/master...HEAD -- 'backend/src/main/java/**/*.java'
git status --short
```

Expected: Javadoc work touches only production Java files already in the PR #37 source diff; the only new non-Java scope is `AGENTS.md` and the spec/plan.

- [ ] **Step 2: Audit Javadoc coverage**

Review every type and public/protected declaration in the listed files. Confirm internal methods with business rules, side effects, transaction/locking, mapping or orchestration have documentation; Lombok-generated accessors remain exempt.

- [ ] **Step 3: Run formatting and full backend verification**

Run:

```bash
cd backend
./gradlew spotlessApply spotlessCheck clean test build
```

Expected: `BUILD SUCCESSFUL`; the two existing `MobilePdfUtilsTest` cases may remain skipped only because `sample.pdf` is unavailable.

- [ ] **Step 4: Verify no runtime or migration scope leaked in**

Run:

```bash
git diff --check origin/master...HEAD
git diff --name-only origin/master...HEAD -- backend/src/main/resources/db/migration
```

Expected: no whitespace errors and no Flyway migration files.

- [ ] **Step 5: Commit final mechanical fixes if needed**

```bash
git add AGENTS.md backend/src/main/java docs/superpowers
git commit -m "chore(backend): finalize Receipt Javadocs"
```

Skip this commit when the worktree is clean.

- [ ] **Step 6: Push and update PR #37**

```bash
git push origin refactor/backend-receipt-hexagonal-boundaries
```

Update the PR body validation notes to mention the Javadoc convention and successful full verification.
