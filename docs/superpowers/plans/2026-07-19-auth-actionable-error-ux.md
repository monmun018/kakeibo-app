# Actionable Authentication Error UX Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver typed, privacy-aware authentication failures and an accessible inline login/registration recovery experience in English, Japanese, and Vietnamese.

**Architecture:** The identity application layer normalizes authentication emails, enforces process-local fixed-window limits, and raises typed auth exceptions. API advice owns the stable Spring contract. The Next.js BFF forwards only allowlisted auth failures, derives registration client identity from nginx-overwritten `X-Real-IP`, and keeps tokens private; the public auth page maps machine codes and safe details into structured localized feedback.

**Tech Stack:** Java 21, Spring Boot 3.3, Spring Data JPA, JUnit 5, Mockito, AssertJ, Next.js App Router, React 19, TypeScript, Tailwind CSS, Vitest, Testing Library.

## Global Constraints

- Duplicate registration returns HTTP 409 with `AUTH_EMAIL_ALREADY_REGISTERED`; pre-check and `users_email_key` race return the same body.
- Unknown-email and wrong-password login return identical HTTP 401 responses with `AUTH_INVALID_CREDENTIALS`.
- Login allows 5 attempts per normalized-email digest in 10 minutes and clears that bucket only after token issuance succeeds.
- Registration allows 5 attempts per normalized-email digest and 20 attempts per server-resolved client digest in 10 minutes.
- Normalize email with `trim()` and lowercase using `Locale.ROOT`; limiter keys and logs never contain raw email.
- The registration client identifier comes from `getRemoteAddr()` on the direct Spring path or nginx-overwritten `X-Real-IP` on the BFF path; browser body values and `X-Forwarded-For` are ignored.
- Rate limiting is process-local; do not add Redis, CAPTCHA, distributed locking, or a countdown.
- `AUTH_RATE_LIMITED` returns HTTP 429, positive integer `details.retryAfterSeconds`, and the same delta-seconds value in `Retry-After`.
- `AUTH_GOOGLE_FAILED` reveals no Google token, claim, issuer, audience, provider response, or verifier message.
- Validation remains `VALIDATION_ERROR`, and the frontend never renders raw server or exception messages.
- The feedback is an inline form alert with title, description, contextual actions, `role="alert"`, assertive live announcement, and focus after failed submit.
- Remove the dead forgot-password anchor; do not add password-reset UI until email delivery exists.
- Preserve opaque BFF session creation, private token storage, Google success handling, and redirect to `/transactions/new`.
- Localize all added copy in English, Japanese, and Vietnamese.
- Do not modify, stage, or commit `docker-compose.prod.yml`.

---

## File map

### Backend production

- Create `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthEmailAlreadyRegisteredException.java`: typed duplicate registration failure.
- Create `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthInvalidCredentialsException.java`: account-enumeration-safe login failure.
- Create `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthRateLimitedException.java`: typed throttle failure with retry seconds.
- Create `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthGoogleFailedException.java`: safe Google credential failure.
- Create `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthRateLimiter.java`: email normalization, SHA-256 keying, fixed-window buckets, paired registration reservation, and login reset.
- Create `backend/src/main/java/com/example/kakeibo/contexts/identity/application/port/DuplicateIdentityEmailException.java`: persistence-port signal for the authoritative duplicate-registration race.
- Modify `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java`: add `clientIdentifier` to `RegisterCommand`.
- Modify `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`: normalized lookup/persistence, limiter calls, typed failures, race translation, and narrow Google failure wrapping.
- Modify `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/external/PersistenceIdentityUserAdapter.java`: flush inserts and translate only `users_email_key`.
- Modify `backend/src/main/java/com/example/kakeibo/api/controller/AuthController.java`: pass `request.getRemoteAddr()` for registration.
- Modify Spring BFF controller/DTOs and `frontend/src/app/api/auth/shared.ts`: carry the ingress-resolved client identifier and allowlist stable auth error responses.
- Modify `backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java`: stable auth error statuses, codes, details, and header.

### Backend tests and operations docs

- Create `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthRateLimiterTest.java`: fixed-window, normalization, privacy, reset, and paired-bucket tests.
- Modify `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthServiceTest.java`: duplicate, login privacy, success reset, normalization, race, and Google tests.
- Create `backend/src/test/java/com/example/kakeibo/contexts/identity/infrastructure/external/PersistenceIdentityUserAdapterTest.java`: email constraint translation and unrelated-integrity propagation.
- Modify `backend/src/test/java/com/example/kakeibo/api/contract/GlobalErrorContractTest.java`: exact status/code/body/details/header assertions.
- Create `backend/src/test/java/com/example/kakeibo/api/controller/AuthControllerTest.java`: resolved remote-address plumbing.
- Modify `docs/en/20_technical/operations/deployment-observability-and-security.md`: English multi-instance limiter limitation.
- Modify `docs/vi/20_technical/operations/deployment-observability-and-security.md`: Vietnamese equivalent.

### Frontend production and tests

- Modify `frontend/src/lib/api-error.ts`: preserve safe details on parsed/request errors.
- Modify `frontend/src/i18n/translations.ts`: add complete auth feedback and action copy in all locales.
- Modify `frontend/src/app/(public)/page.tsx`: structured feedback mapping, alert UI, CTA behavior, retry, field-sensitive clearing, and forgot-password removal.
- Modify `frontend/src/__tests__/api-error.test.ts`: safe detail parsing and raw-message non-presentation.
- Modify `frontend/src/__tests__/login.test.tsx`: all locale copy, CTA state/focus, privacy, rate duration/fallback, retry, accessibility, stale clearing, dead-link removal, and success regressions.

---

### Task 1: Lock the typed backend HTTP contract

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthEmailAlreadyRegisteredException.java`
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthInvalidCredentialsException.java`
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthRateLimitedException.java`
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthGoogleFailedException.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java`
- Modify: `backend/src/test/java/com/example/kakeibo/api/contract/GlobalErrorContractTest.java`

**Interfaces:**
- Produces: `AuthRateLimitedException(long retryAfterSeconds)` and `long retryAfterSeconds()`; the other three exceptions have no public payload.
- Produces: handler methods returning the exact contract from the approved spec.

- [ ] **Step 1: Add failing error-contract tests**

Add one test per exception. The rate-limit assertion must lock both representations of retry time:

```java
@Test
void auth_rate_limit_contract_is_locked() {
    ResponseEntity<ApiErrorResponse> response = handler.handleAuthRateLimited(
            new AuthRateLimitedException(317), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("317");
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().error().code()).isEqualTo("AUTH_RATE_LIMITED");
    assertThat(response.getBody().error().message()).isEqualTo("Too many authentication attempts");
    assertThat(response.getBody().error().details()).containsEntry("retryAfterSeconds", 317L);
}
```

For invalid credentials, create two exception instances and assert their `ApiErrorResponse` values are equal. For Google failure, assert `details` is null and the safe message is exactly `Google authentication failed`.

- [ ] **Step 2: Run the contract test and observe the expected compile failure**

Run: `cd backend && ./gradlew test --tests com.example.kakeibo.api.contract.GlobalErrorContractTest`

Expected: FAIL because the typed exceptions and auth handlers do not exist.

- [ ] **Step 3: Add the minimal typed exceptions and handlers**

Use safe fixed exception messages and validate retry time at construction:

```java
public class AuthRateLimitedException extends RuntimeException {
    private final long retryAfterSeconds;

    public AuthRateLimitedException(long retryAfterSeconds) {
        super("Too many authentication attempts");
        if (retryAfterSeconds < 1) {
            throw new IllegalArgumentException("retryAfterSeconds must be positive");
        }
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
```

The handler for this type constructs `Map.of("retryAfterSeconds", ex.retryAfterSeconds())`, sets `Retry-After`, and uses `HttpStatus.TOO_MANY_REQUESTS`. The other handlers use 409/401/401 and the exact codes/messages in Global Constraints. Auth-specific logging records exception class, status, error code, request ID, and auth user ID without calling `ex.getMessage()`.

- [ ] **Step 4: Run the focused contract test**

Run: `cd backend && ./gradlew test --tests com.example.kakeibo.api.contract.GlobalErrorContractTest`

Expected: PASS.

- [ ] **Step 5: Commit the contract**

```bash
git add backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthEmailAlreadyRegisteredException.java \
  backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthInvalidCredentialsException.java \
  backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthRateLimitedException.java \
  backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthGoogleFailedException.java \
  backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java \
  backend/src/test/java/com/example/kakeibo/api/contract/GlobalErrorContractTest.java
git commit -m "feat(api): add typed authentication error contract"
```

### Task 2: Build the process-local authentication limiter

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthRateLimiter.java`
- Create: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthRateLimiterTest.java`

**Interfaces:**
- Consumes: `AuthRateLimitedException(long retryAfterSeconds)` from Task 1.
- Produces: `String normalizeEmail(String email)`, `void reserveLogin(String email)`, `void resetLogin(String email)`, and `void reserveRegistration(String email, String clientIdentifier)`.
- Produces for package-level tests: `String loginKey(String email)`, `String registrationEmailKey(String email)`, and `String registrationClientKey(String clientIdentifier)`.

- [ ] **Step 1: Add failing fixed-clock tests**

Create the limiter with `Clock.fixed(Instant.parse("2026-07-19T00:00:00Z"), ZoneOffset.UTC)`. Cover:

```java
@Test
void sixth_login_attempt_is_rejected_without_raw_email_in_the_key() {
    for (int attempt = 0; attempt < 5; attempt++) {
        limiter.reserveLogin("  User@Example.COM ");
    }

    assertThatThrownBy(() -> limiter.reserveLogin("user@example.com"))
            .isInstanceOf(AuthRateLimitedException.class)
            .extracting("retryAfterSeconds")
            .isEqualTo(600L);
    assertThat(limiter.loginKey("user@example.com"))
            .doesNotContain("user@example.com")
            .matches("login:email:[0-9a-f]{64}");
}
```

Add tests for `Locale.ROOT` normalization, successful-login reset, expiry restart using a mutable test clock, the sixth login attempt, sixth registration by email, twenty-first registration by client, and paired registration rejection not incrementing the other bucket.

- [ ] **Step 2: Run the limiter test and observe the expected compile failure**

Run: `cd backend && ./gradlew test --tests com.example.kakeibo.contexts.identity.application.AuthRateLimiterTest`

Expected: FAIL because `AuthRateLimiter` does not exist.

- [ ] **Step 3: Implement the minimal limiter**

Use constants `Duration.ofMinutes(10)`, `5`, `5`, and `20`; a `ConcurrentHashMap<String, Bucket>`; and synchronized public reservation/reset methods. Each reservation removes expired entries, computes active buckets, rejects before mutation when a limit is already reached, and otherwise stores count + 1.

```java
record Bucket(Instant windowStartedAt, int attemptCount) {}

String normalizeEmail(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
}

private long retryAfterSeconds(Bucket bucket, Instant now) {
    Instant expiresAt = bucket.windowStartedAt().plus(WINDOW);
    return Math.max(1, Duration.between(now, expiresAt).toSeconds());
}
```

`reserveRegistration` checks both current buckets before writing either one. If both block, throw with the larger remaining delay. SHA-256 uses UTF-8 and lowercase hex; hashing failure becomes `IllegalStateException` because SHA-256 is required by the JVM.

- [ ] **Step 4: Run the focused limiter test**

Run: `cd backend && ./gradlew test --tests com.example.kakeibo.contexts.identity.application.AuthRateLimiterTest`

Expected: PASS.

- [ ] **Step 5: Commit the limiter**

```bash
git add backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthRateLimiter.java \
  backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthRateLimiterTest.java
git commit -m "feat(auth): add process-local authentication limits"
```

### Task 3: Integrate typed failures, normalization, client identity, and duplicate-race handling

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/port/DuplicateIdentityEmailException.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/external/PersistenceIdentityUserAdapter.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/controller/AuthController.java`
- Modify: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthServiceTest.java`
- Create: `backend/src/test/java/com/example/kakeibo/contexts/identity/infrastructure/external/PersistenceIdentityUserAdapterTest.java`
- Create: `backend/src/test/java/com/example/kakeibo/api/controller/AuthControllerTest.java`

**Interfaces:**
- Consumes: limiter methods and typed exceptions from Tasks 1–2.
- Produces: `RegisterCommand(String email, String password, String name, String locale, String clientIdentifier)`.
- Produces: `DuplicateIdentityEmailException` from the persistence adapter only for `users_email_key`.

- [ ] **Step 1: Add failing AuthService tests**

Extend the constructor fixture with a mocked `AuthRateLimiter`. Add tests that assert:

```java
verify(authRateLimiter).reserveRegistration(" User@Example.COM ", "203.0.113.9");
verify(identityUserAccessPort).findByEmail("user@example.com");
verify(identityUserAccessPort).save(argThat(user -> user.email().equals("user@example.com")));
```

Add duplicate pre-check, `DuplicateIdentityEmailException` race translation, unknown email and wrong password both producing `AuthInvalidCredentialsException`, successful login calling `resetLogin(normalizedEmail)`, failed credential or token issuance never resetting, and verifier `IllegalArgumentException` becoming `AuthGoogleFailedException`. Verify a persistence failure after successful Google verification is not wrapped.

- [ ] **Step 2: Add failing adapter and controller tests**

Mock `UserRepository.saveAndFlush`. Build a `DataIntegrityViolationException` whose cause chain contains Hibernate `ConstraintViolationException` with constraint `users_email_key`; assert adapter `save` throws `DuplicateIdentityEmailException`. Use another constraint name and assert the original integrity exception propagates.

For the controller, mock `AuthApplicationService`, set `MockHttpServletRequest.setRemoteAddr("203.0.113.9")`, call registration, capture the command, and assert `clientIdentifier()` is `203.0.113.9` even when the request carries a conflicting `X-Forwarded-For` header.

- [ ] **Step 3: Run the focused service, adapter, and controller tests and observe failure**

Run:

```bash
cd backend
./gradlew test \
  --tests com.example.kakeibo.contexts.identity.application.AuthServiceTest \
  --tests com.example.kakeibo.contexts.identity.infrastructure.external.PersistenceIdentityUserAdapterTest \
  --tests com.example.kakeibo.api.controller.AuthControllerTest
```

Expected: FAIL because the new command field, service behavior, adapter translation, and tests' constructor signatures are absent.

- [ ] **Step 4: Implement the minimal integration**

Registration sequence:

```java
authRateLimiter.reserveRegistration(command.email(), command.clientIdentifier());
String normalizedEmail = authRateLimiter.normalizeEmail(command.email());
if (identityUserAccessPort.findByEmail(normalizedEmail).isPresent()) {
    throw new AuthEmailAlreadyRegisteredException();
}
try {
    return registerNormalized(command, normalizedEmail);
} catch (DuplicateIdentityEmailException ex) {
    throw new AuthEmailAlreadyRegisteredException();
}
```

Login reserves before lookup, uses normalized email for lookup, throws the same typed exception for empty lookup and failed password match, issues tokens, and resets the bucket only after issuance succeeds.

Google wraps only the verifier call:

```java
GoogleIdentity googleIdentity;
try {
    googleIdentity = googleIdTokenVerifier.verify(command.idToken());
} catch (IllegalArgumentException ex) {
    throw new AuthGoogleFailedException();
}
```

The adapter uses `saveAndFlush` and traverses causes by type to find Hibernate `ConstraintViolationException`; it compares `getConstraintName()` exactly with `users_email_key`. No exception-message matching is allowed.

The direct controller passes only `servletRequest.getRemoteAddr()`. The BFF route ignores browser `clientIdentifier` and `X-Forwarded-For`, adds only nginx-overwritten `X-Real-IP` (or `unknown`) to its private allowlisted body, and the shared-secret Spring BFF controller passes that value to `RegisterCommand`.

- [ ] **Step 5: Run the focused tests**

Run the command from Step 3.

Expected: PASS.

- [ ] **Step 6: Run all backend tests**

Run: `cd backend && ./gradlew test`

Expected: `BUILD SUCCESSFUL` with zero failing tests.

- [ ] **Step 7: Commit the backend behavior**

```bash
git add backend/src/main/java/com/example/kakeibo/contexts/identity \
  backend/src/main/java/com/example/kakeibo/api/controller/AuthController.java \
  backend/src/test/java/com/example/kakeibo/contexts/identity \
  backend/src/test/java/com/example/kakeibo/api/controller/AuthControllerTest.java
git commit -m "fix(auth): return actionable privacy-aware failures"
```

### Task 4: Preserve safe API details and add complete localized auth copy

**Files:**
- Modify: `frontend/src/lib/api-error.ts`
- Modify: `frontend/src/i18n/translations.ts`
- Modify: `frontend/src/__tests__/api-error.test.ts`

**Interfaces:**
- Produces: `ParsedApiError.details: Record<string, unknown>` and `ApiRequestError.details`.
- Produces translation keys under `auth.feedback.*` for duplicate, invalid credentials, rate limit, Google, retry, and generic feedback.

- [ ] **Step 1: Add failing parser and localization tests**

Assert safe details survive parsing and request-error construction while the server message is not selected for presentation:

```ts
const error = apiRequestError({
  error: {
    code: "AUTH_RATE_LIMITED",
    message: "provider detail that must stay hidden",
    details: { retryAfterSeconds: 317 },
  },
}, t);

expect(error.details).toEqual({ retryAfterSeconds: 317 });
expect(error.message).not.toContain("provider detail");
```

For each locale, assert every exact title, description, and action from the approved spec resolves to text rather than returning its key.

- [ ] **Step 2: Run the API error test and observe failure**

Run: `cd frontend && npm test -- --run src/__tests__/api-error.test.ts`

Expected: FAIL because parsed/request errors do not expose details and auth translation keys are absent.

- [ ] **Step 3: Implement safe detail retention and translations**

Extend the parsed type and constructor:

```ts
export type ParsedApiError = {
  code?: string;
  serverMessage?: string;
  details: Record<string, unknown>;
  fields: Record<string, { messageKey: string; params?: Record<string, string | number> }>;
};

this.details = error.details;
```

`parseApiError` returns the top-level details record or `{}` without evaluating or displaying arbitrary values. Add the approved EN/JA/VI strings under a consistent `auth.feedback` tree, including `retry` labels `Retry`, `再試行`, and `Thử lại`.

- [ ] **Step 4: Run focused frontend tests and type-check**

Run:

```bash
cd frontend
npm test -- --run src/__tests__/api-error.test.ts
npm run lint
```

Expected: both commands exit 0.

- [ ] **Step 5: Commit parser and copy**

```bash
git add frontend/src/lib/api-error.ts frontend/src/i18n/translations.ts frontend/src/__tests__/api-error.test.ts
git commit -m "feat(frontend): add localized authentication feedback"
```

### Task 5: Build the actionable accessible auth feedback UI

**Files:**
- Modify: `frontend/src/app/(public)/page.tsx`
- Modify: `frontend/src/__tests__/login.test.tsx`

**Interfaces:**
- Consumes: `ApiRequestError.code`, `ApiRequestError.details`, and `auth.feedback.*` translations from Task 4.
- Produces: `AuthFeedback` discriminated union, one focused inline alert, duplicate recovery CTAs, and explicit retry behavior.

- [ ] **Step 1: Add failing duplicate and invalid-credentials tests**

Create a response helper that returns the error envelope. Register an email, return 409 duplicate, and assert both actions. Click `Log in`, then assert email preservation, empty password, login mode, and password focus. In a second render, click `Use another email` and assert the registration input remains mounted, owns focus, and has selection range `[0, value.length]`.

Parameterize invalid-credential UI with unknown-email and wrong-password payload labels but the same API body. Assert both render:

```ts
expect(view.getByRole("alert")).toHaveTextContent("Unable to log in");
expect(view.getByRole("alert")).toHaveTextContent(
  "The email or password is incorrect. Check your details and try again.",
);
expect(view.queryByText(/account exists|not registered/i)).not.toBeInTheDocument();
```

- [ ] **Step 2: Add failing rate, retry, accessibility, clearing, locale, and dead-link tests**

Cover valid `317` seconds rendering `6` minutes, malformed details rendering `10` minutes, and all three locales. Simulate `fetch` rejecting, assert Retry is present, assert the request count does not change before click, then assert exactly one additional auth request after click.

Assert the alert has `role="alert"`, `aria-live="assertive"`, `aria-atomic="true"`, and focus. Edit login email/password and registration email to assert only related feedback clears. Assert `queryByRole("link", { name: /forgot password/i })` is absent and no auth-page anchor has `href="#"`.

- [ ] **Step 3: Run the login tests and observe failure**

Run: `cd frontend && npm test -- --run src/__tests__/login.test.tsx`

Expected: FAIL because the page still stores a string, lacks actions/focus/retry, and renders the dead anchor.

- [ ] **Step 4: Implement structured mapping and shared submit functions**

Define machine state:

```ts
type AuthFeedback =
  | { kind: "email-already-registered" }
  | { kind: "invalid-credentials" }
  | { kind: "rate-limited"; retryAfterSeconds: number }
  | { kind: "google-failed" }
  | { kind: "network"; retry: "password" | "google" }
  | { kind: "generic" };
```

Create a pure mapper that accepts `unknown`, recognizes `ApiRequestError`, validates finite positive retry seconds, and falls back to 600. Split password authentication into `submitPasswordAuth()` so form submission and the explicit retry button call the same function. Google retry clears the script promise/control state and reinitializes the Google button; it never retains or replays a credential.

Use refs for registration email, login password, and alert. Focus the newly rendered alert with `requestAnimationFrame` in an effect keyed by feedback. Duplicate actions use `requestAnimationFrame` after mode changes to focus/select their target inputs.

- [ ] **Step 5: Render the accessible inline alert and remove reset affordance**

Render immediately before submit:

```tsx
<div
  ref={alertRef}
  role="alert"
  aria-live="assertive"
  aria-atomic="true"
  tabIndex={-1}
  className="rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 text-rose-800 outline-none focus-visible:ring-2 focus-visible:ring-rose-300"
>
  <p className="font-semibold">{feedbackCopy.title}</p>
  <p className="mt-1 text-sm">{feedbackCopy.description}</p>
  {feedbackActions}
</div>
```

Actions are semantic `type="button"` controls with visible focus states. Delete the forgot-password `<a href="#">` block entirely. Add field-aware feedback clearing exactly as specified, without clearing feedback on locale changes.

- [ ] **Step 6: Run focused tests, type-check, and frontend build**

Run:

```bash
cd frontend
npm test -- --run src/__tests__/login.test.tsx src/__tests__/api-error.test.ts
npm run lint
npm run build
```

Expected: all commands exit 0; focused Vitest files have zero failures.

- [ ] **Step 7: Commit the UI**

```bash
git add 'frontend/src/app/(public)/page.tsx' frontend/src/__tests__/login.test.tsx
git commit -m "fix(frontend): add actionable authentication recovery"
```

### Task 6: Document operations limits and verify the complete change

**Files:**
- Modify: `docs/en/20_technical/operations/deployment-observability-and-security.md`
- Modify: `docs/vi/20_technical/operations/deployment-observability-and-security.md`

**Interfaces:**
- Consumes: final limiter behavior from Task 2.
- Produces: bilingual operational guidance explaining per-instance counters and the absence of aggregate cluster enforcement.

- [ ] **Step 1: Add matching English and Vietnamese operations notes**

The English note states:

```markdown
### Authentication throttling

Login and registration throttling is process-local. Each backend instance keeps independent 10-minute counters, so a multi-instance deployment permits the configured allowance per instance and a request routed to another instance can enter a fresh bucket. This release does not provide cluster-wide enforcement; use a shared limiter store in a separate hardening change when aggregate limits are required.
```

The Vietnamese note communicates the same limits and deployment implication without adding new behavior.

- [ ] **Step 2: Run fresh full verification**

Run:

```bash
cd backend
./gradlew test

cd ../frontend
npm run lint
npm test -- --run
npm run build

cd ..
git diff --check
git status --short
```

Expected: backend `BUILD SUCCESSFUL`; frontend type-check, all Vitest files, and production build exit 0; `git diff --check` prints no errors; status contains only intended docs changes.

- [ ] **Step 3: Review security and scope invariants**

Run:

```bash
rg -n 'X-Forwarded-For' backend/src/main/java/com/example/kakeibo/contexts/identity frontend/src/app/api/auth/shared.ts
rg -n 'href="#"|forgotPassword' 'frontend/src/app/(public)/page.tsx'
git diff --name-only master...HEAD
```

Expected: the first two searches return no matches; the changed-file list does not include `docker-compose.prod.yml`, a migration, Redis dependency, CAPTCHA, or password-reset UI.

- [ ] **Step 4: Commit operations documentation**

```bash
git add docs/en/20_technical/operations/deployment-observability-and-security.md \
  docs/vi/20_technical/operations/deployment-observability-and-security.md
git commit -m "docs(auth): document process-local throttling"
```

### Task 7: Final review, push, and draft PR

**Files:**
- Review all files from Tasks 1–6.

**Interfaces:**
- Produces: pushed `fix/auth-actionable-error-ux` branch and a draft GitHub pull request targeting `master`.

- [ ] **Step 1: Re-run the full verification gate after the final commit**

Run the complete Task 6 Step 2 command again from a clean checkout.

Expected: every command exits 0 and `git status --short` is empty.

- [ ] **Step 2: Review commit and file scope**

Run:

```bash
git log --oneline --decorate master..HEAD
git diff --stat master...HEAD
git diff --name-only master...HEAD
```

Expected: commits are focused and the diff contains only the approved spec/plan, worktree ignore rule, auth backend/frontend implementation, tests, and bilingual operations notes. `docker-compose.prod.yml` is absent.

- [ ] **Step 3: Push and open a draft PR**

Push `fix/auth-actionable-error-ux` and create a draft PR against `master` with:

- summary of typed error contract, rate limiting, and accessible recovery UI;
- explicit account-enumeration and process-local limiter notes;
- verification results for `./gradlew test`, `npm run lint`, `npm test -- --run`, and `npm run build`;
- config/migration statement: no new environment variables and no database migration;
- screenshots or a note that the PR changes inline auth feedback states and requires visual review.
