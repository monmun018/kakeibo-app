# Mail import external contract gates

## Scope

The Gmail adapter has deterministic MIME fixtures for normal automated tests and separately authorized external Gmail/browser contract gates. No mailbox credential, browser session, forwarding address, verification URL, or token belongs in the repository or normal CI.

## Execution protocol

Normal CI runs `cd backend && ./gradlew test`; tests tagged `live-gmail` are excluded. The separately executable `cd backend && ./gradlew liveGmailTest` task is intentionally strict: it fails if no tagged tests exist.

Task 12 supplies the tagged harness and records its outcomes using the `RedactedGmailEvidence`, `GateStatus`, and `RedactedGateSubresult` records. Authorized operators run the external gates only with approved local credentials using the least-privilege `https://www.googleapis.com/auth/gmail.readonly` scope. The gate must reject credentials with any broader Gmail scope and record only redacted evidence.

Set `MAIL_IMPORT_LIVE_GATE=true`, `MAIL_IMPORT_LIVE_MAILBOX_PROFILE`, `MAIL_IMPORT_LIVE_SCENARIO`, `MAIL_IMPORT_LIVE_USER_ID`, `MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH`, `MAIL_IMPORT_LIVE_GMAIL_SCOPES`, and `MAIL_IMPORT_LIVE_FORWARDING_CONFIRMATION_HASH` only in the operator's local environment. `MAIL_IMPORT_LIVE_GMAIL_SCOPES` is an expected-scope assertion and must be exactly `https://www.googleapis.com/auth/gmail.readonly`; it is not authority for the credential grant. After explicit opt-in, the runner refreshes the configured credential and queries Google's token metadata endpoint for the actual granted scopes. It rejects a missing, broader, or additional grant before any Gmail scenario, and retains neither access/refresh tokens nor token metadata in evidence or errors. `MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH` must be the SHA-256 of the issued alias after trim/lowercase normalization. The runner checks it against `MailImportConnectionService.createOrGet()` before it searches Gmail, without retaining the alias.

Release evidence requires `MAIL_IMPORT_LIVE_SCENARIO=all` and fixed ordering: `verification`, `redirect`, `id-authentication`, `epoch-query`, `refresh-after-restart`, then `automatic-forwarding`. A named selector is diagnostic-only and cannot pass the release gate. `refresh-after-restart` constructs an isolated Gmail adapter after the preceding scenarios, with a new credential instance containing the durable configured refresh token and a deliberately expired access token; its first authenticated `GmailInboxAdapter.search()` must refresh and succeed. Therefore no earlier Gmail call can satisfy this gate from process-local credential state. The redirect scenario requires a found verification session, invokes `MailImportConnectionService.consumeVerificationRedirect()`, retains only its host, and never follows, logs, or serializes the raw URI.

The one `liveGmailTest` task includes both tagged tests, but runs exactly one of them: `MAIL_IMPORT_LIVE_SCENARIO=all ./gradlew liveGmailTest` executes the release gate and skips the diagnostic test; `MAIL_IMPORT_LIVE_SCENARIO=verification ./gradlew liveGmailTest` executes only the named diagnostic and skips the release gate. In either command, set the remaining required `MAIL_IMPORT_LIVE_*` variables in the operator shell before invoking Gradle. Do not run either command without explicit authorization and dedicated local credentials.

Gmail forwarding/filter configuration is a browser-side operation outside the adapter capability. Before the automatic-forwarding scenario, the operator must configure the five fixture routes in the dedicated mailbox and set `MAIL_IMPORT_LIVE_FORWARDING_CONFIRMATION_HASH` to the SHA-256 of `<normalized issued alias>:forwarding-configured`. The runner then independently observes that mailbox through `GmailInboxAdapter`, processes every observed candidate through `MercariProviderAdapter`, and accepts the confirmation only when all five provider result types are present. This is an injected operator attestation checked against mailbox observation, not a placeholder result.

The evidence object retains only a SHA-256 message-ID hash, normalized allowed header names (`authentication-results`, `delivered-to`, `from`), normalized authentication outcomes, and a redirect host. It never retains a message body, token, mailbox address, URI, or query string. A release result is valid only when all six top-level records and all five automatic-forwarding subresults are `PASS`; `NOT_EXECUTED` is never a release pass.

## Current gate record

| Gate | Status | Evidence |
| --- | --- | --- |
| Authorized Gmail/browser contract gate | NOT EXECUTED | Task 12 tagged harness is present; no mailbox, browser, or OAuth authorization was used. |
| Forwarded-message routing | NOT EXECUTED | Deterministic fixture only; no external mailbox was accessed. |
| MIME parser malformed-input handling | NOT EXECUTED | Deterministic fixture only; parser behavior is not implemented in this task. |
| MIME parser oversized-part handling | NOT EXECUTED | Deterministic fixture only; parser behavior is not implemented in this task. |

Task 1 establishes no external acceptance result. Task 12 does not create/delete a mailbox or Gmail filter. Before an authorized run, use a dedicated disposable user and provision the alias, verification mail, and the five fixture filter routes. After the run, remove the five filter routes and forwarding alias, revoke the dedicated test credential if it will not be reused, and delete generated test messages through the approved mailbox procedure. Do not put mailbox data, URLs, tokens, or raw messages in the report.
