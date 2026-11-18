# Backend Package Namespace Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the backend Java root package `com.example.kakeibo` with exactly `kakeibo` without changing HTTP, database, or runtime behavior.

**Architecture:** Perform one atomic namespace rewrite across main and test sources, then move both directory trees so physical paths match package declarations. Update build metadata, package-scanning strings, architecture rules, and active documentation in the same branch; prove completeness with negative searches, Spotless, a Java 25 clean build, and CI container validation.

**Tech Stack:** Java 25, Spring Boot 4.1, Gradle 9.6.1, Spotless 8.9.0, google-java-format 1.35.0, JUnit 5, ArchUnit, GitHub Actions

## Global Constraints

- The new Java root package is exactly `kakeibo`; do not introduce a reverse-domain prefix or compatibility bridge.
- Preserve class names, bounded-context layout, HTTP contracts, Flyway migrations, database schema, environment variables, and unrelated runtime configuration.
- Main sources must live under `backend/src/main/java/kakeibo` and tests under `backend/src/test/java/kakeibo`.
- Active source, configuration, tests, and current documentation must not retain `com.example.kakeibo`; historical specs/plans may retain it only when explicitly describing the old baseline.
- All Java files remain compliant with the existing Spotless/google-java-format gate.

---

### Task 1: Establish the rename baseline and namespace contract

**Files:**
- Inspect: `backend/src/main/java/com/example/kakeibo/**`
- Inspect: `backend/src/test/java/com/example/kakeibo/**`
- Inspect: `backend/build.gradle`
- Inspect: `AGENTS.md`
- Inspect: `docs/20_engineering/architecture/current-backend-architecture.md`

**Interfaces:**
- Consumes: merged `origin/master` with Java 25 and Spotless already enabled
- Produces: an exact inventory of old namespace references and a green pre-rename test baseline

- [ ] **Step 1: Prove the old namespace is present and the new source roots are absent**

Run:

```bash
test -d backend/src/main/java/com/example/kakeibo
test -d backend/src/test/java/com/example/kakeibo
test ! -e backend/src/main/java/kakeibo
test ! -e backend/src/test/java/kakeibo
rg --hidden -l 'com\.example\.kakeibo' --glob '!.git/**' backend AGENTS.md docs/20_engineering
```

Expected: all four directory assertions pass and the search lists Java source/test files plus Gradle/config/documentation references.

- [ ] **Step 2: Run the pre-rename backend baseline**

Run:

```bash
cd backend && ./gradlew test
```

Expected: `BUILD SUCCESSFUL` on Java 25. Tests requiring Docker may be skipped only through the existing Testcontainers policy when no daemon exists.

### Task 2: Rename Java packages and physical source trees atomically

**Files:**
- Move: `backend/src/main/java/com/example/kakeibo/**` → `backend/src/main/java/kakeibo/**`
- Move: `backend/src/test/java/com/example/kakeibo/**` → `backend/src/test/java/kakeibo/**`
- Modify: every project Java file containing `com.example.kakeibo`

**Interfaces:**
- Consumes: Java fully qualified names rooted at `com.example.kakeibo`
- Produces: equivalent fully qualified names rooted at `kakeibo`, including package declarations, imports, scanning strings, and ArchUnit package rules

- [ ] **Step 1: Apply the exact namespace replacement to main and test trees**

Run from repository root:

```bash
find backend/src/main/java backend/src/test/java -type f \( -name '*.java' -o -name '*.md' \) -exec perl -pi -e 's/com\.example\.kakeibo/kakeibo/g' {} +
```

Expected: Java declarations/imports and project-local package strings use `kakeibo`; unrelated `com.example` strings are untouched.

- [ ] **Step 2: Move both package roots to paths matching their declarations**

Run from repository root:

```bash
mkdir -p backend/src/main/java backend/src/test/java
mv backend/src/main/java/com/example/kakeibo backend/src/main/java/kakeibo
mv backend/src/test/java/com/example/kakeibo backend/src/test/java/kakeibo
rmdir backend/src/main/java/com/example backend/src/main/java/com
rmdir backend/src/test/java/com/example backend/src/test/java/com
```

Expected: the old path hierarchy is gone and Git recognizes the files as renames after content similarity analysis.

- [ ] **Step 3: Verify package declarations match physical paths**

Run:

```bash
test -f backend/src/main/java/kakeibo/bootstrap/KakeiboApplication.java
test -f backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java
test ! -e backend/src/main/java/com
test ! -e backend/src/test/java/com
if rg -n '^package com\.example\.kakeibo|^import com\.example\.kakeibo' backend/src; then exit 1; fi
```

Expected: both representative files exist under the new roots and no old Java package/import remains.

- [ ] **Step 4: Run Spotless and compile immediately after the move**

Run:

```bash
cd backend && ./gradlew spotlessApply compileTestJava
```

Expected: `BUILD SUCCESSFUL`. Any failure naming an old fully qualified class is fixed by replacing only that exact project namespace reference.

- [ ] **Step 5: Commit the atomic Java tree rename**

```bash
git add backend/src/main/java backend/src/test/java
git commit -m "refactor(backend): rename java package namespace"
```

### Task 3: Align build metadata and active documentation

**Files:**
- Modify: `backend/build.gradle`
- Modify: `AGENTS.md`
- Modify: `docs/20_engineering/architecture/current-backend-architecture.md`
- Modify: `docs/20_engineering/backend/backend-package-and-context-map.md`
- Modify: `.github/workflows/docker-build-check.yml`
- Modify: `frontend/src/__tests__/auth-source-audit.test.ts`
- Modify: `frontend/src/__tests__/observability-contract.test.ts`

**Interfaces:**
- Consumes: renamed root package `kakeibo`
- Produces: Gradle coordinates and current contributor/architecture documentation aligned with the new namespace

- [ ] **Step 1: Update the Gradle group**

Change:

```groovy
group = 'com.example.kakeibo'
```

to:

```groovy
group = 'kakeibo'
```

- [ ] **Step 2: Update active package documentation**

Replace the contributor package convention with:

```markdown
package `kakeibo.*`
```

Replace the root of the architecture tree and current backend package map with:

```text
kakeibo
```

Do not rewrite historical Java 25 migration specs/plans whose old namespace text documents a prior baseline.

Update CI path filters and frontend source-audit fixtures from `backend/src/**/java/com/example/kakeibo/**` to `backend/src/**/java/kakeibo/**` so namespace-sensitive checks continue observing the moved files.

- [ ] **Step 3: Verify active non-source references**

Run:

```bash
rg --hidden -n 'com\.example\.kakeibo|com/example/kakeibo' --glob '!.git/**' \
  backend/build.gradle AGENTS.md .github/workflows/docker-build-check.yml \
  docs/20_engineering frontend/src/__tests__
```

Expected: no output and exit status `1`.

- [ ] **Step 4: Commit metadata and documentation**

```bash
git add backend/build.gradle AGENTS.md .github/workflows/docker-build-check.yml \
  docs/20_engineering frontend/src/__tests__
git commit -m "docs(backend): align package namespace references"
```

### Task 4: Prove completeness and runtime compatibility

**Files:**
- Verify: entire repository except `.git` and explicitly historical design/plan documents
- Verify: `backend/build/reports/tests/test/index.html`

**Interfaces:**
- Consumes: completed source-path and metadata rename
- Produces: evidence that no active old namespace remains and Spring/ArchUnit tests still discover the application correctly

- [ ] **Step 1: Run the negative namespace and path checks**

Run:

```bash
test ! -e backend/src/main/java/com/example/kakeibo
test ! -e backend/src/test/java/com/example/kakeibo
test -d backend/src/main/java/kakeibo
test -d backend/src/test/java/kakeibo
rg --hidden -n 'com\.example\.kakeibo|com/example/kakeibo' --glob '!.git/**' \
  --glob '!docs/90_archive/superpowers/specs/2026-08-07-backend-package-namespace-design.md' \
  --glob '!docs/90_archive/superpowers/plans/2026-08-07-backend-package-namespace.md' \
  --glob '!docs/90_archive/superpowers/specs/2026-08-06-java25-google-java-format-design.md' \
  --glob '!docs/90_archive/superpowers/plans/2026-08-06-java25-google-java-format.md' .
```

Expected: all path assertions pass and `rg` returns no output with exit status `1`.

- [ ] **Step 2: Run formatting verification**

Run:

```bash
cd backend && ./gradlew spotlessCheck
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Run the full clean build**

Run:

```bash
cd backend && ./gradlew clean build
```

Expected: `BUILD SUCCESSFUL`, zero test failures, and only the pre-existing intentional Testcontainers skips when Docker is unavailable.

- [ ] **Step 4: Inspect the compiled application class namespace**

Run:

```bash
javap -verbose backend/build/classes/java/main/kakeibo/bootstrap/KakeiboApplication.class | rg 'Classfile|major version'
```

Expected: class path ends in `kakeibo/bootstrap/KakeiboApplication.class` and major version is `69` for Java 25.

- [ ] **Step 5: Review repository diff integrity**

Run:

```bash
git status --short
git diff --check
git diff --stat origin/master...HEAD
git diff --find-renames --summary origin/master...HEAD
```

Expected: no unstaged implementation changes, no whitespace errors, and source/test changes are predominantly detected as renames.

### Task 5: Publish and monitor the draft PR

**Files:**
- No additional source files

**Interfaces:**
- Consumes: verified local commits on `refactor/backend-package-namespace`
- Produces: mergeable draft PR into `master` with passing Docker/CI validation

- [ ] **Step 1: Push the branch**

```bash
git push -u origin refactor/backend-package-namespace
```

- [ ] **Step 2: Open a draft PR**

Create a draft PR titled:

```text
refactor(backend): rename package namespace to kakeibo
```

The PR body must summarize the atomic source/test move, Gradle/documentation updates, binary compatibility impact, negative namespace search, Spotless result, Java 25 clean build, and test counts.

- [ ] **Step 3: Monitor GitHub Actions**

Wait for the repository's Docker build check. Expected: backend ARM image and production-infrastructure validation succeed. If a check fails, inspect the exact job logs, fix the root cause, rerun local verification, commit, push, and monitor the replacement run.
