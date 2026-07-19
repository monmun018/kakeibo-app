# Actionable Authentication Errors Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans and superpowers:test-driven-development. Every production change follows a failing test.

**Goal:** Replace generic authentication failures with secure, actionable, localized feedback through Spring, the Next.js BFF, and the public auth form.

**Architecture:** Spring owns stable typed auth error semantics. The Next.js BFF owns public attempt throttling and preserves safe upstream envelopes. The client maps codes into structured localized form feedback and recovery actions.

**Tech Stack:** Java 21, Spring Boot 3, JUnit 5, Next.js App Router, TypeScript, Vitest, Testing Library.

## Global Constraints

- Unknown email and wrong password must be publicly indistinguishable.
- Never render raw backend exception messages.
- Keep `PASSWORD_RESET_EXPOSE_TOKEN=false`; remove the dead reset link.
- Keep successful BFF session behavior unchanged.
- Store no raw email or client IP in limiter keys.
- Do not modify unrelated files.

---

### Task 1: Lock Spring auth semantics

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthFailureException.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java`
- Test: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthServiceTest.java`
- Test: `backend/src/test/java/com/example/kakeibo/api/contract/GlobalErrorContractTest.java`

- [ ] Add failing service tests for duplicate registration, both invalid-login paths, normalized email lookup, counter reset after success, throttling, and Google verification failure.
- [ ] Add failing handler contract tests for 409/401/429 codes and retry metadata.
- [ ] Run focused Gradle tests and confirm expected failures.
- [ ] Add the minimal typed exception and service/handler mappings.
- [ ] Re-run focused tests until green.

### Task 2: Preserve errors and throttle at the BFF

**Files:**
- Create: `frontend/src/app/api/auth/rate-limit.ts`
- Modify: `frontend/src/app/api/auth/shared.ts`
- Test: `frontend/src/__tests__/bff-auth-routes.test.ts`
- Test: `frontend/src/__tests__/auth-rate-limit.test.ts`

- [ ] Add failing tests for preserving safe upstream envelopes and `Retry-After`.
- [ ] Add failing tests for login email limits, registration email/client limits, normalization, hashed keys, and reset after success.
- [ ] Run focused Vitest tests and confirm expected failures.
- [ ] Implement the process-local limiter and safe upstream forwarding.
- [ ] Re-run focused tests until green.

### Task 3: Add actionable form feedback

**Files:**
- Create: `frontend/src/lib/auth-error.ts`
- Modify: `frontend/src/app/(public)/page.tsx`
- Modify: `frontend/src/i18n/translations.ts`
- Test: `frontend/src/__tests__/login.test.tsx`
- Test: `frontend/src/__tests__/api-error.test.ts`

- [ ] Add failing presenter tests for all auth codes and three locales.
- [ ] Add failing component tests for duplicate actions, secure invalid-login copy, rate-limit fallback, focus, stale-feedback clearing, and absent reset link.
- [ ] Run focused Vitest tests and confirm expected failures.
- [ ] Implement structured feedback, localized keys, actions, and accessible focus behavior.
- [ ] Re-run focused tests until green.

### Task 4: Verify and publish

- [ ] Run `cd backend && ./gradlew test`.
- [ ] Run `cd frontend && npm run lint`.
- [ ] Run `cd frontend && npm test`.
- [ ] Review the complete diff against the approved design.
- [ ] Confirm GitHub Actions on the draft PR passes.
