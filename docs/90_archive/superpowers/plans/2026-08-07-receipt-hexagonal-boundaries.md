# Receipt Hexagonal Boundaries Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move receipt orchestration behind application-owned Hexagonal ports, enforce the dependency direction, and document the Kakeibo modular-monolith Command/Query/Event architecture without changing API or schema behavior.

**Architecture:** Receipt use cases move under `receipt.application.workflow` and operate on framework-free receipt models plus capability ports. JPA, OCR/parser implementations, object storage, Micrometer, JWT preview tokens and outbox persistence remain infrastructure adapters. ArchUnit makes the new boundary executable, while canonical docs explain the complete modular-monolith flow.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, ArchUnit, JUnit 5, Mockito, Gradle, Spotless, PostgreSQL outbox, RabbitMQ.

## Global Constraints

- Preserve every HTTP endpoint, request/response field, status code and receipt state transition.
- Do not add or modify Flyway migrations or database schema.
- Do not alter RabbitMQ exchange/queue/routing-key, retry, locking or delivery semantics.
- Keep transaction and pessimistic/optimistic locking behavior equivalent.
- Do not add command bus, query bus, event sourcing or a read database.
- Create ports only for persistence, external services, messaging, metrics, security token and configuration boundaries.
- Do not add an intermediate stored record between receipt model and JPA entity.
- Keep the two mobile PDF tests skipped when `sample.pdf` is unavailable.

---

### Task 1: Add failing receipt boundary guardrails

**Files:**
- Modify: `backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java`

**Interfaces:**
- Consumes: existing ArchUnit package scan rooted at `kakeibo`.
- Produces: rules forbidding the legacy receipt workflow package and receipt application dependencies on receipt infrastructure, JPA and Spring Data.

- [ ] **Step 1: Add a rule that names the production break**

Add rules equivalent to:

```java
@ArchTest
static final ArchRule no_legacy_receipt_workflow_package =
    noClasses().should().resideInAPackage("kakeibo.contexts.receipt.workflow..");

@ArchTest
static final ArchRule receipt_application_does_not_depend_on_infrastructure =
    noClasses()
        .that()
        .resideInAPackage("kakeibo.contexts.receipt.application..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "kakeibo.contexts.receipt.infrastructure..",
            "jakarta.persistence..",
            "org.springframework.data..");
```

- [ ] **Step 2: Run the architecture test and verify RED**

Run:

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests kakeibo.architecture.ArchitectureRulesTest
```

Expected: FAIL because current use cases reside in `kakeibo.contexts.receipt.workflow`.

- [ ] **Step 3: Commit the failing guardrail**

```bash
git add backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java
git commit -m "test(backend): define receipt hexagonal boundary"
```

---

### Task 2: Introduce framework-free receipt models and persistence ports

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptSession.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptProcessingJob.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptDraft.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptDraftCorrection.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/ReceiptConfirmRequest.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/domain/ReceiptOcrStates.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptSessionStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptJobStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptDraftStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptConfirmationStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/ReceiptPersistenceMapper.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptSessionStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptJobStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptDraftStore.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptConfirmationStore.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/infrastructure/persistence/ReceiptPersistenceMapperTest.java`

**Interfaces:**
- `ReceiptSessionStore`: `save`, `findOwned`, `findOwnedForUpdate`, `findPage`, `findExpiredAwaitingUpload`, `saveAll`.
- `ReceiptJobStore`: `save`, `findForUpdate`, `findAll`, `findActive`, `findMaxAttemptNo`, `findQueuedTimedOut`, `findRunningTimedOut`.
- `ReceiptDraftStore`: `save`, `saveAndFlush`, `saveAll`, `findByReceiptId`, `findByReceiptIdWithReceipt`, `findForUpdate`, `findWithRawPayloadsBefore`, `saveCorrection`, `confirmCorrections`.
- `ReceiptConfirmationStore`: `findOwnedByIdempotencyKey`, `findForUpdate`, `save`.
- Domain models carry the same state used by workflows but use receipt/session IDs rather than JPA associations where possible.

- [ ] **Step 1: Write mapper round-trip tests before models/mapper exist**

Tests construct hand-written entity fixtures for session, job, draft, correction and confirm request, then assert literal IDs, statuses, versions, timestamps, audit fields and relationship IDs after `toModel` and `toEntity` mapping. The production break caught is dropping a persisted field during the boundary conversion.

- [ ] **Step 2: Run mapper tests and verify RED**

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests '*ReceiptPersistenceMapperTest'
```

Expected: compilation failure because the mapper and domain models do not exist.

- [ ] **Step 3: Add minimal models and mapper**

Use mutable domain objects with constructors/factories for new workflow state and explicit getters/setters for existing state transitions. Do not add JPA or Spring annotations. Mapper signatures are explicit:

```java
ReceiptSession toModel(ReceiptSessionEntity entity);
ReceiptProcessingJob toModel(ReceiptProcessingJobEntity entity);
ReceiptDraft toModel(ReceiptDraftEntity entity);
ReceiptDraftCorrection toModel(ReceiptDraftCorrectionEntity entity);
ReceiptConfirmRequest toModel(ReceiptConfirmRequestEntity entity);
```

Mapping back loads or receives the current entity so generated IDs, `@Version` and JPA relationships are preserved rather than replaced blindly.

- [ ] **Step 4: Run mapper tests and verify GREEN**

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests '*ReceiptPersistenceMapperTest'
```

Expected: PASS.

- [ ] **Step 5: Add store ports and JPA adapters**

Each adapter delegates query/locking behavior to the existing Spring Data repository and maps only at the boundary. For example:

```java
@Component
@RequiredArgsConstructor
class JpaReceiptSessionStore implements ReceiptSessionStore {
  private final ReceiptSessionRepository repository;
  private final ReceiptPersistenceMapper mapper;

  @Override
  public Optional<ReceiptSession> findOwned(UUID receiptId, UUID userId) {
    return repository.findByIdAndUserId(receiptId, userId).map(mapper::toModel);
  }
}
```

- [ ] **Step 6: Run focused persistence and receipt tests**

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests 'kakeibo.contexts.receipt.*' --tests '*ReceiptPersistenceMapperTest'
```

Expected: PASS for existing tests and new mapper tests.

- [ ] **Step 7: Commit persistence boundary**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/domain backend/src/main/java/kakeibo/contexts/receipt/application/port backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence backend/src/test/java/kakeibo/contexts/receipt/infrastructure/persistence
git commit -m "refactor(receipt): add persistence capability ports"
```

---

### Task 3: Move external, messaging, configuration and observability contracts inward

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptOcrPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptTextParserPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptObjectStoragePort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptEventOutboxPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptMetricsPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptConfigurationPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptPreviewTokenPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptProcessingException.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/OcrProcessor.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/ReceiptObjectStorage.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/llm/ReceiptTextParser.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/observability/ReceiptOcrMetrics.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxAdapter.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/ReceiptConfigurationAdapter.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/ReceiptPreviewTokenAdapter.java`
- Delete: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ReceiptProcessingException.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxAdapterTest.java`

**Interfaces:**
- OCR/parser input and output records are nested in application-owned ports.
- `ReceiptEventOutboxPort.appendJobQueued(...)` owns the application event input; adapter creates `ReceiptOcrJobQueuedEvent` and `OutboxEventEntity`.
- `ReceiptMetricsPort` returns framework-free `TimerHandle` and `ObservationHandle` interfaces; Micrometer types never cross the port.
- `ReceiptConfigurationPort` exposes only receipt workflow policy values used by application.
- `ReceiptPreviewTokenPort` signs and verifies preview-token claims without exposing `JwtService`.

- [ ] **Step 1: Write outbox adapter behavior test**

The test supplies literal event fields, invokes `appendJobQueued`, captures the real saved `OutboxEventEntity`, deserializes its payload and checks event ID/type, receipt ID, job ID, attempt number and timestamp. It catches a broken event schema or missing durable append.

- [ ] **Step 2: Run the adapter test and verify RED**

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests '*ReceiptEventOutboxAdapterTest'
```

Expected: compilation failure because the port/adapter does not exist.

- [ ] **Step 3: Add application contracts and infrastructure adapters**

Existing OCR/parser/storage components implement the application-owned interfaces. Their algorithms and configuration remain unchanged. Metrics wrappers close/stop their underlying Micrometer samples without exposing Micrometer classes.

- [ ] **Step 4: Run focused adapter tests and verify GREEN**

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests '*ReceiptEventOutboxAdapterTest' --tests '*RemoteImageOcrAdapterTest' --tests '*ReceiptOcrRabbitConfigTest'
```

Expected: PASS.

- [ ] **Step 5: Commit external capability boundary**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/application backend/src/main/java/kakeibo/contexts/receipt/infrastructure backend/src/test/java/kakeibo/contexts/receipt/infrastructure
git commit -m "refactor(receipt): invert infrastructure capabilities"
```

---

### Task 4: Migrate receipt workflows to application-owned models and ports

**Files:**
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/CleanupRawPayloadsUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/CleanupRawPayloadsUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/ConfirmDraftUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ConfirmDraftUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/FailTimedOutJobsUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/FailTimedOutJobsUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/GetDraftUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/GetDraftUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/GetPreviewUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/GetPreviewUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/GetReceiptUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/GetReceiptUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/ListReceiptsUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ListReceiptsUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/ProcessQueuedJobUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ProcessQueuedJobUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/ReceiptOcrUseCaseSupport.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ReceiptOcrUseCaseSupport.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/RegisterUploadUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/RegisterUploadUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/RetryReceiptUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/RetryReceiptUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/UpdateDraftUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/UpdateDraftUseCase.java`
- Move: `backend/src/main/java/kakeibo/contexts/receipt/workflow/UploadBinaryUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/UploadBinaryUseCase.java`
- Delete: `backend/src/main/java/kakeibo/contexts/receipt/workflow/package-info.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptOcrApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/maintenance/ReceiptOcrMaintenanceJob.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrJobConsumer.java`
- Test: existing receipt workflow, controller, messaging and OCR tests.

**Interfaces:**
- Public methods and nested command/query/result records on `ReceiptOcrApplicationService` remain unchanged.
- Workflow constructors receive only application ports, other contexts' application ports/services, application helpers and framework-neutral libraries.
- No workflow imports `receipt.infrastructure`, `platform.messaging.outbox`, `platform.security`, JPA, Spring Data, Micrometer or Observation.

- [ ] **Step 1: Convert query and maintenance workflows**

Replace repository/entity access in list, detail, draft, preview, cleanup and timeout flows with store ports/domain models. Run focused tests after each logical group.

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests 'kakeibo.contexts.receipt.*'
```

- [ ] **Step 2: Convert upload and retry workflows**

Use configuration, object storage, session store, job store and event-outbox ports. Preserve content sniffing, file validation, attempt numbering and outbox payload.

- [ ] **Step 3: Convert OCR processing workflow**

Use OCR/parser/metrics/store ports and domain models. Preserve stage transitions, raw-payload storage, audit metadata, failure mapping and transaction behavior.

- [ ] **Step 4: Convert update and confirm workflows**

Use draft/confirmation stores and framework-free metrics/observation handles. Preserve optimistic version, pessimistic lock, idempotency request hash, ledger transaction creation and report snapshot call.

- [ ] **Step 5: Move package and update callers**

Move all use cases only after infrastructure imports have been removed. Update façade, scheduled job and RabbitMQ consumer imports. Delete the legacy workflow package.

- [ ] **Step 6: Run architecture and receipt tests and verify GREEN**

```bash
cd backend
JAVA_TOOL_OPTIONS='-javaagent:/tmp/kakeibo-gradle-home/caches/modules-2/files-2.1/org.mockito/mockito-core/5.23.0/a5cf3cf244300e4cd05f779827cf50d373a8460e/mockito-core-5.23.0.jar' GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test --tests kakeibo.architecture.ArchitectureRulesTest --tests 'kakeibo.contexts.receipt.*'
```

Expected: PASS; no class resides under `kakeibo.contexts.receipt.workflow`.

- [ ] **Step 7: Commit workflow migration**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt backend/src/test/java/kakeibo/contexts/receipt backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java
git commit -m "refactor(receipt): move workflows behind hexagonal ports"
```

---

### Task 5: Document the canonical backend architecture

**Files:**
- Create: `docs/20_engineering/architecture/backend-modular-monolith-architecture.md`
- Modify: `docs/20_engineering/architecture/current-backend-architecture.md`
- Modify: `docs/20_engineering/backend/backend-package-and-context-map.md`

**Interfaces:**
- Canonical docs describe only the post-refactor source state.
- The overview document contains the approved KAKEIBO diagram verbatim plus separate Command, Query and Event/Outbox diagrams.

- [ ] **Step 1: Write architecture overview**

Include:

```text
KAKEIBO → Modular Monolith → Bounded Contexts → Hexagonal boundaries
        → Command/Query → Domain/Projection → Outbox → RabbitMQ
```

Explain synchronous command success, read-your-writes queries, eventual side effects, package ownership, port direction and record retention policy.

- [ ] **Step 2: Update current architecture and package map**

Document `receipt.application.workflow`, `receipt.application.port`, `receipt.domain.model` and infrastructure adapters. Remove the old `receipt.workflow` exception and retain explicit debt that is outside this PR.

- [ ] **Step 3: Check links and namespace references**

```bash
rg -n 'com\.example\.kakeibo|contexts\.receipt\.workflow|contexts/receipt/workflow' docs/20_engineering docs/90_archive/superpowers/specs/2026-08-07-receipt-hexagonal-boundaries-design.md
```

Expected: no stale namespace or old workflow package in canonical current-state docs; historical design references are allowed only when explicitly labeled as the pre-refactor state.

- [ ] **Step 4: Commit documentation**

```bash
git add docs/20_engineering
git commit -m "docs(backend): describe modular monolith command query flows"
```

---

### Task 6: Full verification and PR readiness

**Files:**
- Verify all files changed since `origin/master`.

**Interfaces:**
- Produces a clean, formatted branch with no schema change and complete test evidence.

- [ ] **Step 1: Apply and check formatting**

```bash
cd backend
GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew spotlessApply spotlessCheck
```

- [ ] **Step 2: Run full tests and build**

```bash
cd backend
JAVA_TOOL_OPTIONS='-javaagent:/tmp/kakeibo-gradle-home/caches/modules-2/files-2.1/org.mockito/mockito-core/5.23.0/a5cf3cf244300e4cd05f779827cf50d373a8460e/mockito-core-5.23.0.jar' GRADLE_USER_HOME=/tmp/kakeibo-gradle-home ./gradlew test build
```

Expected: BUILD SUCCESSFUL; exactly the existing two sample-PDF tests may be skipped.

- [ ] **Step 3: Verify architectural and migration scope**

```bash
git diff --check origin/master...HEAD
git diff --name-only origin/master...HEAD -- backend/src/main/resources/db/migration
rg -n '^import kakeibo\.contexts\.receipt\.infrastructure' backend/src/main/java/kakeibo/contexts/receipt/application
rg -n '^package kakeibo\.contexts\.receipt\.workflow' backend/src/main/java
```

Expected: no whitespace errors, no migration files, and no forbidden imports or legacy package declarations.

- [ ] **Step 4: Review the complete diff**

Compare implementation and docs against every acceptance criterion in `docs/90_archive/superpowers/specs/2026-08-07-receipt-hexagonal-boundaries-design.md`. Fix Critical and Important review findings, then rerun the complete verification commands.

- [ ] **Step 5: Commit any final mechanical fixes**

```bash
git add backend docs
git commit -m "chore(backend): finalize receipt boundary refactor"
```

Skip this commit when the worktree is already clean.
