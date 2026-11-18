# Mercari Subject Variant and Parser Contract Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix PR #66 review findings and support future Mercari payment subject variants without weakening body or authenticity validation.

**Architecture:** Keep classification inside the Mercari infrastructure parser. Exact subjects remain the first path; a generic payment subject can fall back to a known body payment method. Funding remains a parsed evidence map and is invalid when no funding evidence exists.

**Tech Stack:** Java 25, Spring Boot, JUnit 5, AssertJ, Gradle Spotless.

## Global Constraints

- Preserve `MercariAuthenticityPolicy` and the trusted-message boundary.
- Preserve existing provider type/status values and add only `GOOGLE_PAY_PAYMENT` for the new known method.
- Never infer a funding source when the email contains no funding label.
- Unknown subjects or unknown body payment methods must not become parsed candidates.
- Preserve unrelated untracked files, including `scripts/`.

### Task 1: Add failing parser regressions

**Files:**
- Modify: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/provider/mercari/MercariProviderAdapterTest.java`
- Create: `backend/src/test/resources/mail-import/mercari/google-pay-payment.eml`
- Create: `backend/src/test/resources/mail-import/mercari/no-funding.eml`

- [ ] **Step 1: Add a Google Pay body-method test**

  Use an unrecognized but payment-shaped subject, a body containing `取引方法: Google Pay`, and assert `GOOGLE_PAY_PAYMENT` with `posted` status and the literal parsed transaction values.

- [ ] **Step 2: Add an unknown-method rejection test**

  Use the same generic payment subject with `取引方法: Unknown Wallet` and assert `UnsupportedMessageType`.

- [ ] **Step 3: Add a no-funding rejection test**

  Use a complete transaction body without any of the three funding labels and assert `ParseFailed`.

- [ ] **Step 4: Run the focused tests and verify RED**

  Run `cd backend && ./gradlew test --tests kakeibo.contexts.imports.mail.infrastructure.provider.mercari.MercariProviderAdapterTest`.

  Expected result: the new Google Pay and no-funding tests fail against the current parser, while existing tests continue to pass.

### Task 2: Implement body-aware classification and strict funding evidence

**Files:**
- Modify: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/provider/mercari/MercariMessageParser.java`

- [ ] **Step 1: Parse body before classification**

  Normalize the body before selecting the type so the parser can use `取引方法` or `決済方法` only when the subject has the payment-notification suffix.

- [ ] **Step 2: Map known body methods**

  Map `Google Pay` to `GOOGLE_PAY_PAYMENT`, retain existing exact subject mappings, and return `UnsupportedMessageType` for unknown methods.

- [ ] **Step 3: Require at least one funding label**

  Remove the `CREDIT = totalAmount` fallback. Preserve zero defaults for omitted individual labels, but return `ParseFailed` when all funding labels are absent.

- [ ] **Step 4: Run the focused tests and verify GREEN**

  Re-run the focused Mercari test and confirm all tests pass.

### Task 3: Close the live-gate and documentation gaps

**Files:**
- Modify: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/ConfiguredLiveGmailScenarioRunner.java`
- Modify: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/LiveGmailReleaseGateTest.java`
- Modify: `docs/90_archive/superpowers/specs/2026-08-09-mail-import-design.md`
- Modify: `docs/90_archive/superpowers/plans/2026-08-09-mail-import-mvp.md`

- [ ] **Step 1: Add Apple Pay to forwarding release evidence**

  Include `APPLE_PAY_PAYMENT` in the forwarding type list and the expected redacted release subresults.

- [ ] **Step 2: Update supported-type documentation**

  Document Apple Pay and Google Pay payment types and clarify that subject variants are accepted only with a known body payment method and valid transaction fields.

- [ ] **Step 3: Run non-live gate tests**

  Run the focused Gmail scenario/release-gate unit tests without live credentials and confirm they pass or are skipped only by their documented assumptions.

### Task 4: Final verification

- [ ] **Step 1: Run formatting and diff checks**

  Run `cd backend && ./gradlew spotlessCheck` and `git diff --check`.

- [ ] **Step 2: Review the actual diff**

  Confirm only parser, tests, gate coverage, representative fixtures, and relevant Mail Import docs changed; confirm `scripts/` remains untouched.

- [ ] **Step 3: Run the focused full verification**

  Run `cd backend && ./gradlew test --tests kakeibo.contexts.imports.mail.infrastructure.provider.mercari.MercariProviderAdapterTest` and the Gmail unit-test selectors used by the gate.
