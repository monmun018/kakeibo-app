# Actionable Authentication Error UX

**Date:** 2026-07-19
**Status:** Approved
**Scope:** Spring auth error semantics, Next.js BFF propagation/throttling, and the public login/register form

## Problem

Expected auth failures are currently collapsed into generic `BAD_REQUEST` responses in Spring. The BFF then discards the upstream error envelope and returns only `{ authenticated: false }`. The form finally presents a generic string, so users cannot tell whether to correct credentials, switch to login, use another email, wait, or retry.

The visible forgot-password link points to `#`. Password-reset email delivery does not exist and `PASSWORD_RESET_EXPOSE_TOKEN=false`, so that link is a dead end.

## Decisions

- Duplicate registration returns HTTP 409 with `AUTH_EMAIL_ALREADY_REGISTERED`.
- Unknown login email and wrong password both return the same HTTP 401 envelope with `AUTH_INVALID_CREDENTIALS`.
- Invalid Google authentication returns HTTP 401 with `AUTH_GOOGLE_FAILED`.
- Throttling returns HTTP 429 with `AUTH_RATE_LIMITED`, `details.retryAfterSeconds`, and `Retry-After`.
- Spring uses typed auth failures; raw exception messages are diagnostic only.
- The BFF preserves safe upstream 4xx error envelopes and relevant retry metadata.
- Public throttling lives at the BFF boundary: login is limited to five attempts per normalized email per ten minutes; registration is limited to five attempts per normalized email and twenty per client key per ten minutes. Email and client identifiers are SHA-256 digests in memory, never raw values.
- The client key prefers the reverse proxy's overwritten `X-Real-IP`; it falls back to the final `X-Forwarded-For` hop and then a shared unknown-client bucket. The limiter is process-local and is risk reduction, not a distributed control.
- A successful login clears its login counter.
- The form uses structured inline feedback with title, description, and actions. It has `role="alert"`, `aria-live="assertive"`, and receives focus after a failed submission.
- The dead forgot-password link is removed until email delivery exists.

## User-facing behavior

Duplicate registration:

- VI: “Email này đã được sử dụng” / “Địa chỉ email này đã gắn với một tài khoản. Bạn có thể đăng nhập hoặc dùng một email khác.”
- EN: “This email is already in use” / “This email is linked to an account. You can log in or use a different email.”
- JA: “このメールアドレスは使用されています” / “このメールアドレスはアカウントに登録されています。ログインするか、別のメールアドレスを使用してください。”
- Actions: switch to login while preserving email and clearing password; or stay in registration and focus/select the email.

Invalid login:

- VI: “Không thể đăng nhập” / “Email hoặc mật khẩu chưa đúng. Hãy kiểm tra lại thông tin rồi thử lại.”
- EN: “Unable to log in” / “The email or password is incorrect. Check your details and try again.”
- JA: “ログインできません” / “メールアドレスまたはパスワードが正しくありません。入力内容を確認して、もう一度お試しください。”

Rate limit:

- VI: “Bạn đã thử quá nhiều lần” / “Vui lòng chờ {minutes} phút trước khi thử lại.”
- EN: “Too many attempts” / “Wait {minutes} minutes before trying again.”
- JA: “試行回数が多すぎます” / “{minutes}分待ってから、もう一度お試しください。”
- Missing or malformed retry details fall back to ten minutes.

Network failures retain the existing localized recovery guidance and add an explicit retry action. Editing a relevant credential clears stale feedback.

## Data flow

```text
browser form
  -> same-origin Next auth route
  -> BFF validation and attempt limiter
  -> internal Spring BFF auth endpoint
  -> typed auth result or typed auth failure
  -> Spring safe error envelope
  -> BFF preserves safe status/code/details
  -> frontend maps code to localized feedback and actions
```

Successful session creation, cookies, token storage in Redis, and redirect behavior remain unchanged.

## Tests

- Spring service tests lock duplicate email, indistinguishable invalid credentials, normalization, successful-login reset, rate limiting, and Google failure.
- Spring contract tests lock status, code, details, and retry headers.
- BFF tests lock upstream error preservation, public throttling, retry metadata, normalization, and success reset.
- Frontend tests lock three-locale copy, duplicate actions, preserved email/cleared password/focus, secure login copy, alert accessibility, stale-feedback clearing, and removal of the dead reset link.
- Full backend tests, frontend type-check, frontend tests, and GitHub Actions must pass before the PR is marked ready.
