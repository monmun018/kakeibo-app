# Actionable Authentication Error UX

**Date:** 2026-07-16
**Baseline:** latest `master` checkout
**Scope:** authentication error contract, process-local authentication throttling, and the login/registration feedback UI
**Status:** design approved; written specification pending user review

---

## 1. Outcome

Authentication failures must tell users what they can safely do next without exposing raw backend exceptions or revealing whether a login email belongs to an account. Registration with an existing email is the one deliberate exception: the UI identifies the duplicate and offers direct paths to log in or use another email.

The delivered behavior has these properties:

- duplicate registration is actionable rather than a generic bad-request message;
- unknown-email login and wrong-password login are indistinguishable at the HTTP and UI layers;
- repeated login and registration requests receive a bounded wait duration;
- Google credential failures expose no token or provider details;
- network failures offer an explicit, user-initiated retry;
- the inline alert is localized, keyboard accessible, announced by assistive technology, and focused after a failed submit;
- the current opaque BFF session success flow, private token handling, session cookie, and redirect remain unchanged;
- the dead forgot-password link is removed until password-reset email delivery exists.

## 2. Current problem on `master`

The current backend uses `IllegalArgumentException` for duplicate registration, invalid login credentials, login throttling, and several Google authentication failures. `GlobalExceptionHandler` converts those exceptions to HTTP 400 with `BAD_REQUEST`.

The frontend parses the error payload but presents `BAD_REQUEST` as generic localized copy and does not use the server message. The auth page stores only one error string, so it cannot render contextual actions. Its “Forgot password?” link points to `#`, while reset tokens are not delivered by email and `PASSWORD_RESET_EXPOSE_TOKEN` defaults to `false`.

This specification replaces that behavior with typed failures and structured UI feedback. It does not make raw exception messages user-facing.

## 3. Product and security decisions

### 3.1 Account-enumeration boundary

Login protects account privacy. An unknown email and an incorrect password must return the same status, error code, public message, body shape, localized title, localized description, and available actions. Timing equalization beyond the password encoder's existing behavior is outside this change.

Registration intentionally identifies an already-used email and offers a login CTA. This is an accepted product trade-off: it improves recovery during signup but exposes account existence at that endpoint. Registration throttling reduces automated abuse but does not eliminate that disclosure.

### 3.2 Trusted client identifier

Registration's client limit uses the remote address already resolved at the trusted ingress. In the production path nginx overwrites `X-Real-IP` with `$remote_addr`; the Next.js BFF reads only that server-controlled value, ignores `X-Forwarded-For` and any browser-supplied `clientIdentifier`, then passes it over the shared-secret-protected internal request. The legacy direct Spring endpoint uses `HttpServletRequest.getRemoteAddr()`. No authentication code parses an `X-Forwarded-For` chain.

If the resolved remote address is null or blank, the limiter uses the literal normalized value `unknown`. That fallback is deliberately conservative: unresolved clients share one bucket, so 20 such attempts can temporarily throttle unrelated registrations on the same backend instance. The BFF emits a PII-free warning whenever this fallback is used; production operators should treat it as an ingress misconfiguration signal.

### 3.3 Password reset

The forgot/reset-password backend endpoints remain unchanged. The auth page removes the forgot-password anchor and does not replace it with a reset CTA. A reset entry point can return only after email delivery is implemented and tested with token exposure disabled.

## 4. HTTP error contract

All responses keep the existing envelope:

```json
{
  "error": {
    "code": "AUTH_INVALID_CREDENTIALS",
    "message": "Authentication failed",
    "details": null
  }
}
```

The frontend selects user-facing copy by `error.code`. It may read documented values from `details`, but it never displays `error.message`, exception messages, token content, constraint names, or provider responses.

| Condition | HTTP | Code | Public server message | Details | Headers |
|---|---:|---|---|---|---|
| Registration email already exists, whether found by pre-check or database race | 409 | `AUTH_EMAIL_ALREADY_REGISTERED` | `Email already registered` | `null` | none |
| Login email is unknown | 401 | `AUTH_INVALID_CREDENTIALS` | `Authentication failed` | `null` | none |
| Login password is wrong | 401 | `AUTH_INVALID_CREDENTIALS` | `Authentication failed` | `null` | none |
| Login or registration limit is exceeded | 429 | `AUTH_RATE_LIMITED` | `Too many authentication attempts` | `{ "retryAfterSeconds": <positive integer> }` | `Retry-After: <same integer>` |
| Google credential cannot be accepted | 401 | `AUTH_GOOGLE_FAILED` | `Google authentication failed` | `null` | none |
| Bean validation fails | 400 | `VALIDATION_ERROR` | existing validation message | existing `details.fields` | none |

For `AUTH_RATE_LIMITED`, `retryAfterSeconds` is the ceiling of the remaining fixed-window duration in seconds and is never less than `1`. The `Retry-After` header uses the delta-seconds form and exactly matches the detail value.

Unexpected database failures, token issuance failures, and unclassified provider/infrastructure failures remain `INTERNAL_ERROR`; they are not relabeled as a credential failure. Existing non-authentication `IllegalArgumentException` handling is not redesigned by this change.

## 5. Backend design

### 5.1 Typed authentication failures

Add authentication-specific runtime exceptions under the identity application layer:

- `AuthEmailAlreadyRegisteredException`;
- `AuthInvalidCredentialsException`;
- `AuthRateLimitedException`, carrying a positive `retryAfterSeconds` value;
- `AuthGoogleFailedException`.

`GlobalExceptionHandler` gets explicit handlers for these types before the existing broad handlers. Each handler emits the status, code, safe message, details, and headers defined above. Logging includes status, code, request ID, and exception type; it must not log a raw email, password, Google credential, provider payload, or database constraint value.

The service selects exception types by control flow, never by comparing exception message strings.

### 5.2 Email normalization

One shared helper normalizes every limiter email input as:

```java
email.trim().toLowerCase(Locale.ROOT)
```

The normalized email is used for limiter identity and identity lookups performed by the changed login/register paths. Persisted registration email uses the normalized value so pre-check, lookup, and database uniqueness operate on the same canonical representation.

Limiter keys and limiter logs never contain the raw or normalized email. The normalized email is UTF-8 encoded and hashed with SHA-256; the lowercase hexadecimal digest is used in keys.

### 5.3 Process-local fixed-window limiter

Introduce a focused `AuthRateLimiter` component with an injected `Clock`. It stores fixed-window buckets in `ConcurrentHashMap` and updates a bucket atomically with `compute`. A bucket contains `windowStartedAt` and `attemptCount`.

The three key spaces are distinct:

```text
login:email:<sha256(normalized email)>
register:email:<sha256(normalized email)>
register:client:<sha256(normalized resolved remote address)>
```

Hashing the client identifier as well as email avoids retaining raw network identifiers in memory. The digest helper is deterministic and covered by a unit test; logs may include the key-space name but not its unhashed input.

Rules:

| Flow | Bucket | Window | Allowed requests | First rejected request |
|---|---|---:|---:|---:|
| Login | normalized-email digest | 10 minutes | 5 | 6th |
| Registration | normalized-email digest | 10 minutes | 5 | 6th |
| Registration | resolved-client digest | 10 minutes | 20 | 21st |

An incoming request reserves its attempt before credential lookup or duplicate-email lookup. Spring bean validation still runs before the service, so requests rejected by request DTO validation do not consume an application-level bucket.

When a window has expired, the next request starts a new window with count `1`. A successful login removes its email bucket only after token issuance succeeds. Invalid credentials and token/session issuance failures remain counted. A request rejected by the limiter does not perform credential lookup.

Registration checks the email and client buckets for the same request. The operation is synchronized inside the process so a rejected request cannot partially consume one registration bucket while leaving the other unchanged. A successful registration does not reset registration buckets.

Expired entries are removed opportunistically during limiter operations so the map does not grow without bound during normal traffic. No background scheduler is required.

This first version is process-local. In a multi-instance deployment each instance has independent counters, so aggregate allowed attempts scale with the number of instances and routing changes can move a client to a fresh bucket. This limitation must be documented in the runtime/operations notes. Shared Redis state, distributed locking, CAPTCHA, and adaptive risk scoring are not part of this change.

### 5.4 Controller plumbing

The public `AuthController.register` passes `request.getRemoteAddr()`. On the primary BFF path, the Next.js route allowlists registration fields, adds the nginx-overwritten `X-Real-IP` value or `unknown`, and calls `BffAuthController` with `X-BFF-Secret`. `BffAuthController` accepts the resulting private `clientIdentifier`. Neither layer parses `X-Forwarded-For`.

`RegisterCommand` gains a `clientIdentifier` field. Login remains limited only by normalized email and therefore does not require client plumbing.

### 5.5 Duplicate-registration race

The normal path checks `findByEmail(normalizedEmail)` and throws `AuthEmailAlreadyRegisteredException` when a user is already present.

The database remains authoritative. `PersistenceIdentityUserAdapter` must surface the insert constraint during the adapter call and translate only the PostgreSQL `users_email_key` unique violation into a dedicated identity-port exception. Other integrity violations propagate unchanged. `AuthService.register` catches that dedicated exception and throws `AuthEmailAlreadyRegisteredException`.

Consequently, the pre-check path and concurrent-insert race produce the exact same HTTP 409 response body. The implementation must not infer this condition from an exception message string.

### 5.6 Google failure boundary

Expected Google credential rejection, including an invalid ID token or unavailable Google-login configuration, becomes `AuthGoogleFailedException`. The public response is always `AUTH_GOOGLE_FAILED` with no token, claim, issuer, audience, provider response, or verifier detail.

The service must not catch every exception around the complete Google-login transaction. Persistence failures, default-category provisioning failures, and token issuance failures remain server errors rather than being disguised as credential failures.

## 6. Frontend error model

Replace `error: string | null` on the auth page with structured state. The state retains stable machine data rather than already-translated prose:

```ts
type AuthFeedback =
  | { kind: "email-already-registered" }
  | { kind: "invalid-credentials" }
  | { kind: "rate-limited"; retryAfterSeconds: number }
  | { kind: "google-failed" }
  | { kind: "network"; retry: "password" | "google" }
  | { kind: "generic" };
```

This allows a locale change to rerender the current feedback correctly and prevents raw backend text from entering the component state.

`parseApiError` retains the existing field-validation parsing and also returns a safe `details` record. `ApiRequestError` carries `code` and `details`. Auth response handling throws `apiRequestError(payload, t)` rather than creating `Error` from `extractErrorMessage`. Other frontend callers of the shared helper keep their existing behavior.

The auth page maps only known auth codes to auth feedback. Unknown codes use localized generic feedback. `retryAfterSeconds` is accepted only when it is a finite positive number; it is rounded up to an integer. A missing, zero, negative, string, infinite, or otherwise malformed value falls back to `600` seconds.

The displayed wait is:

```ts
Math.max(1, Math.ceil(retryAfterSeconds / 60))
```

No client countdown is shown.

## 7. Inline feedback component

Feedback appears inside the form, immediately before the primary submit button. It uses the existing inline error visual language: subtle error background, error border, readable high-contrast text, and the page's established radius and spacing tokens. It is not sent through `NotificationProvider` because the failure and recovery actions belong to the current form.

The alert contains:

1. a concise, semibold title;
2. a separate description beneath it;
3. an action row only when the feedback kind defines actions.

The container uses:

```tsx
role="alert"
aria-live="assertive"
aria-atomic="true"
tabIndex={-1}
```

After a failed password submit, failed Google submit, or failed Google-script initialization creates new feedback, an effect waits for the alert to render and calls `alertRef.current?.focus()`. Focus is not moved for ordinary field edits or when feedback is cleared. Buttons use semantic `<button type="button">` elements and retain visible keyboard focus styles.

## 8. Localized copy

### 8.1 Duplicate registration

| Locale | Title | Description | Primary action | Secondary action |
|---|---|---|---|---|
| VI | Email này đã được sử dụng | Địa chỉ email này đã gắn với một tài khoản. Bạn có thể đăng nhập hoặc dùng một email khác. | Đăng nhập | Dùng email khác |
| EN | This email is already in use | This email is linked to an account. You can log in or use a different email. | Log in | Use another email |
| JA | このメールアドレスは使用されています | このメールアドレスはアカウントに登録されています。ログインするか、別のメールアドレスを使用してください。 | ログイン | 別のメールアドレスを使う |

### 8.2 Invalid login credentials

| Locale | Title | Description |
|---|---|---|
| VI | Không thể đăng nhập | Email hoặc mật khẩu chưa đúng. Hãy kiểm tra lại thông tin rồi thử lại. |
| EN | Unable to log in | The email or password is incorrect. Check your details and try again. |
| JA | ログインできません | メールアドレスまたはパスワードが正しくありません。入力内容を確認して、もう一度お試しください。 |

The same copy is used for unknown email and wrong password. Neither case has an account-specific CTA.

### 8.3 Rate limit

| Locale | Title | Description |
|---|---|---|
| VI | Bạn đã thử quá nhiều lần | Vui lòng chờ {minutes} phút trước khi thử lại. |
| EN | Too many attempts | Wait {minutes} minutes before trying again. |
| JA | 試行回数が多すぎます | {minutes}分待ってから、もう一度お試しください。 |

### 8.4 Network failure

| Locale | Title | Description | Action |
|---|---|---|---|
| VI | Không thể kết nối với hệ thống | Kiểm tra kết nối mạng rồi thử lại. | Thử lại |
| EN | Cannot connect to the system | Check your connection and try again. | Retry |
| JA | システムに接続できません | 接続を確認して、もう一度お試しください。 | 再試行 |

The title and description may reuse the existing `NETWORK_ERROR` translations. The action receives an auth-specific key.

### 8.5 Google failure

| Locale | Title | Description |
|---|---|---|
| VI | Không thể đăng nhập bằng Google | Không thể hoàn tất đăng nhập bằng Google. Vui lòng thử lại. |
| EN | Unable to log in with Google | Google sign-in could not be completed. Try again. |
| JA | Googleでログインできません | Googleでのログインを完了できませんでした。もう一度お試しください。 |

### 8.6 Generic auth failure

Unknown auth failures reuse the existing localized fallback title and description. They expose no raw server message and have no recovery CTA beyond the normal form submit control.

## 9. Recovery interactions

### 9.1 “Log in” from duplicate registration

On activation:

1. copy the exact entered registration email value into the login email state;
2. switch to login mode;
3. clear the password;
4. clear feedback;
5. after the login password input mounts, focus it.

The entered email remains visible. Registration profile fields remain in their existing state so switching back does not unexpectedly erase unrelated input.

### 9.2 “Use another email”

On activation:

1. remain in registration mode;
2. clear feedback;
3. focus the registration email/contact input;
4. select its complete current value so typing replaces it.

The action does not clear other registration fields.

### 9.3 Network “Retry”

The action records whether the failed operation was password auth or Google auth. No retry happens automatically on render, focus, reconnect, or state change.

For password auth, clicking “Retry” resubmits the current mode and current field values once through the same submit function. For Google auth, clicking “Retry” reinitializes the Google sign-in control; it does not replay or retain a failed Google credential. The retry button is disabled while its operation is in progress.

### 9.4 Clearing stale feedback

Feedback is cleared only by edits relevant to that result:

| Feedback | Edits that clear it |
|---|---|
| Duplicate registration | registration email/contact |
| Invalid credentials | login email or password |
| Login rate limit | login email |
| Registration rate limit | registration email/contact |
| Password-auth network or generic failure | the active mode's email/contact or password |
| Google failure | a new Google attempt or mode change |

Changing language does not clear feedback; structured state allows it to be translated in place. Switching auth mode clears feedback unless the switch is the duplicate-registration “Log in” recovery flow, which performs its own ordered clear and focus behavior.

## 10. Success-flow preservation

Successful password and Google authentication continue to:

- accept the existing `AuthResponse` shape;
- persist authentication using `persistAuth`;
- mark the session authenticated;
- clear the password where the current flow clears it;
- redirect to `/transactions/new`;
- keep refresh-token cookie behavior unchanged.

Error-state refactoring must preserve the browser-facing `/api/auth/*` BFF endpoints, opaque-session response `{ "authenticated": true }`, Google button rendering, and successful redirect. The BFF may extend only its private registration body with the trusted client identifier and may forward only allowlisted stable auth error envelopes.

## 11. Files expected to change during implementation

The implementation plan may refine exact test-file placement, but the intended ownership is:

| Area | Expected change |
|---|---|
| `backend/src/main/java/com/example/kakeibo/contexts/identity/application` | typed auth failures, normalization, limiter integration, success reset, duplicate-race translation, Google failure boundary |
| `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java` | registration client identifier plumbing |
| `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/external/PersistenceIdentityUserAdapter.java` | translate the email unique-constraint race only |
| Spring auth controllers and BFF auth DTOs | pass the server-resolved registration client identifier through the shared-secret internal contract |
| `backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java` | status/code/details/header contract |
| `frontend/src/lib/api-error.ts` | retain safe details and structured request errors |
| `frontend/src/app/(public)/page.tsx` | structured feedback, alert, actions, focus, retry, stale-state clearing, dead-link removal |
| `frontend/src/app/api/auth/shared.ts` | trusted client plumbing and allowlisted auth-error forwarding without exposing tokens |
| `frontend/src/i18n/translations.ts` | complete EN/JA/VI auth copy |
| backend and frontend test sources | contract, limiter, interaction, accessibility, and success regressions |

No database migration, Redis dependency, CAPTCHA package, email provider, notification toast, or new password-reset UI is required.

## 12. Test specification

Implementation follows test-driven development: add a focused failing test, observe the expected failure, make the minimum production change, and rerun the focused test before proceeding.

### 12.1 Backend service and limiter tests

- duplicate registration pre-check throws `AuthEmailAlreadyRegisteredException`;
- unknown email and wrong password both throw `AuthInvalidCredentialsException` and neither exposes account existence;
- a successful login removes the login limiter bucket;
- five login requests in one window are allowed and the sixth is throttled;
- registration's sixth request for one normalized email is throttled;
- registration's twenty-first request for one resolved client is throttled;
- registration does not partially consume one bucket when the paired bucket rejects;
- `trim()` and `Locale.ROOT` lowercase variants share one email bucket;
- limiter keys do not contain the raw or normalized email;
- expired windows restart at count `1` using an injected clock;
- retry seconds are positive and equal the ceiling of remaining window time;
- expected Google verifier rejection throws `AuthGoogleFailedException` without credential/provider data;
- unrelated Google-flow infrastructure exceptions are not converted to `AuthGoogleFailedException`.

### 12.2 Backend HTTP and persistence tests

- duplicate registration returns HTTP 409 and `AUTH_EMAIL_ALREADY_REGISTERED`;
- unknown email and wrong password return byte-equivalent HTTP 401 bodies with `AUTH_INVALID_CREDENTIALS`;
- throttling returns HTTP 429, numeric `details.retryAfterSeconds`, and an equal `Retry-After` header;
- Google credential failure returns HTTP 401 and `AUTH_GOOGLE_FAILED` with no verifier detail;
- request DTO validation continues to return HTTP 400 and `VALIDATION_ERROR` with field details;
- a concurrent email unique-constraint violation is translated to the same duplicate-registration contract as the pre-check;
- a non-email integrity violation is not translated to duplicate registration;
- browser spoofed `clientIdentifier` and `X-Forwarded-For` values are ignored; the BFF uses only ingress-overwritten `X-Real-IP`, while direct Spring registration uses `getRemoteAddr()`.

### 12.3 Frontend localization and parsing tests

- duplicate, invalid-credentials, rate-limit, network, and Google copy is present for EN, JA, and VI;
- malformed or missing `retryAfterSeconds` falls back to 10 minutes;
- valid retry seconds use ceiling-to-minutes formatting;
- raw server messages are not rendered for known or unknown auth errors;
- unknown-email and wrong-password payloads render identical feedback.

### 12.4 Frontend interaction and accessibility tests

- duplicate feedback renders “Log in” and “Use another email” in each locale;
- “Log in” switches mode, preserves the entered email, clears password, and focuses password;
- “Use another email” stays in registration, focuses the email/contact input, and selects its value;
- the alert has `role="alert"`, an assertive live region, atomic announcement, and programmatic focus after failure;
- editing each related field clears stale feedback according to the table above;
- network failure renders Retry, and no retry occurs until that button is clicked;
- one click causes exactly one password request or one Google-control reinitialization;
- the retry action is disabled while the retry is active;
- no forgot-password anchor or `href="#"` remains on the auth page;
- successful login, registration, and Google login still persist auth and redirect to `/transactions/new`.

## 13. Verification gates for implementation

Focused tests run throughout the red-green-refactor cycle. Before implementation is declared complete, run:

```bash
cd backend
./gradlew test

cd ../frontend
npm run lint
npm test
npm run build
```

Manual verification covers all three locales, keyboard-only navigation, screen-reader announcement behavior, duplicate CTA focus transitions, invalid-credential privacy, rate-limit minute formatting, a simulated offline retry, Google failure copy, and the unchanged success redirect.

## 14. Out of scope

- Redis or another distributed limiter store;
- CAPTCHA, device fingerprinting, adaptive throttling, or risk scoring;
- countdown timers;
- password-reset email delivery or password-reset UI;
- parsing `X-Forwarded-For` or trusting browser-supplied client identifiers;
- a broader redesign of non-authentication errors;
- changes to success token, cookie, refresh, or redirect behavior;
- timing equalization work beyond the current password-check behavior.

## 15. Security references

- [OWASP Authentication Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html)
- [Auth0: explicit duplicate-signup errors and user-enumeration risk](https://support.auth0.com/center/s/article/How-to-Show-a-Specific-Auth0-Error-Message-When-a-User-Signs-Up-with-an-Existing-Email)
- [Clerk privacy-preserving sign-in-or-up flow](https://clerk.com/docs/guides/development/custom-flows/authentication/sign-in-or-up)
