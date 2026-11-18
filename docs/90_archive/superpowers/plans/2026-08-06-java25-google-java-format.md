# Java 25 and Google Java Format Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Nâng backend lên Java 25 và bắt buộc toàn bộ Java production/test tuân thủ google-java-format trong Gradle build.

**Architecture:** Gradle wrapper và Spring Boot được nâng thành một build chain hỗ trợ Java 25; Spotless là adapter duy nhất chạy google-java-format và nối format check vào lifecycle `check`. Docker tiếp tục xuất cùng boot JAR và runtime contract, chỉ thay JDK/JRE base image sang Temurin 25.

**Tech Stack:** Java 25, Spring Boot 4.1.0, Gradle 9.6.1, Spotless 8.9.0, google-java-format 1.35.0, Eclipse Temurin 25, JUnit 5, Docker.

## Global Constraints

- Java toolchain, test JVM, build image và runtime image đều dùng Java 25.
- Spotless 8.9.0 chạy google-java-format 1.35.0 với Google style mặc định.
- Format toàn bộ `backend/src/main/java/**/*.java` và `backend/src/test/java/**/*.java`; không dùng ratchet hay exclude source cũ.
- `./gradlew build` phải fail khi `spotlessCheck` phát hiện format lệch.
- Không tắt test, hạ Java target hoặc thêm suppression chung để che regression.
- Không thay đổi nghiệp vụ, schema, frontend hoặc OCR service nếu build contract không yêu cầu.
- Giữ nguyên Docker artifact `/app/app.jar`, port `8080` và Java entrypoint.
- Hoàn tất bằng draft pull request từ `chore/backend-java25-formatting`.

---

## File Map

- `backend/build.gradle`: version plugin, Java toolchain, dependency alignment và Spotless configuration.
- `backend/gradle/wrapper/gradle-wrapper.properties`: Gradle 9.6.1 distribution metadata.
- `backend/gradle/wrapper/gradle-wrapper.jar`, `backend/gradlew`, `backend/gradlew.bat`: wrapper artifacts do Gradle 9.6.1 sinh lại.
- `backend/src/main/java/**/*.java`: source được google-java-format chuẩn hóa và chỉ sửa compatibility khi compiler/test chỉ ra lỗi.
- `backend/src/test/java/**/*.java`: test được format; assertion/config chỉ đổi khi Spring Boot 4 migration yêu cầu.
- `backend/Dockerfile`: Temurin 25 build/runtime images.
- `AGENTS.md`: Java version và formatter commands cho contributor.

### Task 1: Establish the pre-upgrade baseline

**Files:**
- Read: `backend/build.gradle`
- Read: `backend/gradle/wrapper/gradle-wrapper.properties`
- Test: `backend/src/test/java/**/*.java`

**Interfaces:**
- Consumes: Java 21 / Spring Boot 3.3.2 baseline at commit `c9c3678`.
- Produces: Recorded baseline test result used to distinguish existing failures from upgrade regressions.

- [ ] **Step 1: Record tool versions**

Run: `cd backend && ./gradlew --version`

Expected: Gradle 8.14; JVM may be the local launcher JVM, while project toolchain remains Java 21.

- [ ] **Step 2: Run the current backend tests**

Run: `cd backend && ./gradlew test`

Expected: PASS. If infrastructure-dependent tests are skipped by their existing assumptions, record the exact skip count without changing them.

### Task 2: Upgrade the Java and Spring build chain and add the formatting gate

**Files:**
- Modify: `backend/build.gradle`
- Modify: `backend/gradle/wrapper/gradle-wrapper.properties`
- Modify: `backend/gradle/wrapper/gradle-wrapper.jar`
- Modify: `backend/gradlew`
- Modify: `backend/gradlew.bat`

**Interfaces:**
- Consumes: Maven Central and Gradle Plugin Portal artifacts.
- Produces: Gradle tasks `spotlessApply`, `spotlessCheck`, Java 25 compilation/test toolchain, Spring Boot 4.1.0 build.

- [ ] **Step 1: Regenerate the wrapper for Gradle 9.6.1**

Run: `cd backend && ./gradlew wrapper --gradle-version 9.6.1 --distribution-type bin`

Expected: wrapper properties, JAR and scripts are updated; `./gradlew --version` reports Gradle 9.6.1.

- [ ] **Step 2: Update the build configuration**

Apply these exact build-level changes in `backend/build.gradle`:

```groovy
plugins {
    id 'org.springframework.boot' version '4.1.0'
    id 'io.spring.dependency-management' version '1.1.7'
    id 'com.diffplug.spotless' version '8.9.0'
    id 'java'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

spotless {
    java {
        target 'src/main/java/**/*.java', 'src/test/java/**/*.java'
        removeUnusedImports()
        googleJavaFormat('1.35.0')
    }
}

tasks.named('check') {
    dependsOn tasks.named('spotlessCheck')
}
```

Remove `ext['testcontainers.version']` and the explicit Testcontainers BOM import so Spring Boot 4.1 manages one coherent Testcontainers version. Remove explicit versions from `flyway-core` and `flyway-database-postgresql` so the Spring Boot BOM manages the Flyway modules together. Preserve explicit versions for dependencies outside the Spring Boot BOM until compilation proves they conflict.

- [ ] **Step 3: Prove the new formatting gate detects existing source**

Run: `cd backend && ./gradlew spotlessCheck`

Expected: FAIL with a list of Java format violations before `spotlessApply` is run.

- [ ] **Step 4: Compile on Java 25 and repair concrete migration errors**

Run: `cd backend && ./gradlew compileJava --stacktrace`

Expected: PASS on a Java 25 compiler. For every compiler error, change only the referenced source or dependency declaration, rerun the same command, and retain the complete error-to-fix mapping for the PR notes.

- [ ] **Step 5: Commit the build-chain change**

```bash
git add backend/build.gradle backend/gradle/wrapper backend/gradlew backend/gradlew.bat
git commit -m "build(backend): upgrade to java 25 toolchain"
```

### Task 3: Normalize all Java source and fix test regressions

**Files:**
- Modify: `backend/src/main/java/**/*.java`
- Modify: `backend/src/test/java/**/*.java`

**Interfaces:**
- Consumes: `spotlessApply` and Java 25/Spring Boot 4.1 build from Task 2.
- Produces: Entire Java source tree accepted by `spotlessCheck`, with backend behavior protected by the existing JUnit suite.

- [ ] **Step 1: Apply google-java-format to all Java files**

Run: `cd backend && ./gradlew spotlessApply`

Expected: every production and test Java file is formatted; unused imports are removed.

- [ ] **Step 2: Verify formatter idempotence**

Run: `cd backend && ./gradlew spotlessCheck && git diff --check`

Expected: PASS with no formatting or whitespace errors.

- [ ] **Step 3: Run the complete test suite on Java 25**

Run: `cd backend && ./gradlew test --stacktrace`

Expected: PASS. For each failure, use the failing test name and stack trace as the regression contract, make the smallest compatible Spring Boot 4/Spring Framework 7 change, and rerun that test with `./gradlew test --tests '<fully.qualified.TestName>'` before rerunning the suite.

- [ ] **Step 4: Reapply and recheck formatting after compatibility fixes**

Run: `cd backend && ./gradlew spotlessApply spotlessCheck test`

Expected: PASS.

- [ ] **Step 5: Commit normalized source and compatibility fixes**

```bash
git add backend/src/main/java backend/src/test/java backend/build.gradle
git commit -m "chore(backend): apply google java format"
```

### Task 4: Upgrade the Docker runtime and contributor instructions

**Files:**
- Modify: `backend/Dockerfile`
- Modify: `AGENTS.md`

**Interfaces:**
- Consumes: Java 25 boot JAR build from Tasks 2-3.
- Produces: Docker image with Java 25 and unchanged `/app/app.jar`, port and entrypoint contracts; documented formatter workflow.

- [ ] **Step 1: Change both Docker stages to Temurin 25**

Use these exact base image families while preserving the remaining Dockerfile instructions:

```dockerfile
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
FROM eclipse-temurin:25-jre AS runner
```

- [ ] **Step 2: Update contributor instructions**

Change the backend description in `AGENTS.md` from Java 21 to Java 25. Replace the backend command line with:

```markdown
- Backend: `cd backend && ./gradlew spotlessApply` to format Java, `./gradlew spotlessCheck` to verify formatting, `./gradlew build`, `./gradlew test`, and `./gradlew bootRun`.
```

- [ ] **Step 3: Build the backend image**

Run: `docker build -t kakeibo-backend:java25 ./backend`

Expected: image build succeeds and produces `/app/app.jar`.

- [ ] **Step 4: Verify the runtime JVM**

Run: `docker run --rm --entrypoint java kakeibo-backend:java25 -version`

Expected: output identifies Java 25 Eclipse Temurin.

- [ ] **Step 5: Commit runtime and documentation changes**

```bash
git add backend/Dockerfile AGENTS.md
git commit -m "chore(backend): run application on java 25"
```

### Task 5: Final verification and draft pull request

**Files:**
- Verify: all files changed from `master...HEAD`

**Interfaces:**
- Consumes: completed Java 25, formatter, source, Docker and documentation changes.
- Produces: pushed branch and draft GitHub pull request with reproducible evidence.

- [ ] **Step 1: Run all local gates from a clean Gradle invocation**

Run: `cd backend && ./gradlew --no-daemon clean spotlessCheck test build`

Expected: BUILD SUCCESSFUL and `build` includes `spotlessCheck`.

- [ ] **Step 2: Inspect scope and generated noise**

Run: `git status --short && git diff --check && git diff --stat master...HEAD && git log --oneline master..HEAD`

Expected: only design/plan, backend build/source/runtime and `AGENTS.md` changes; no credentials, local caches or unrelated files.

- [ ] **Step 3: Push the branch**

Run: `git push -u origin chore/backend-java25-formatting`

Expected: branch is present on `origin` with upstream configured.

- [ ] **Step 4: Open a draft pull request**

Title: `chore(backend): upgrade to Java 25 and enforce formatting`

The body must summarize exact tool versions, Spring Boot 4 compatibility fixes, full-tree format impact, Docker runtime impact, and results for `spotlessCheck`, tests, build and Docker verification. Open against `master` as draft.
