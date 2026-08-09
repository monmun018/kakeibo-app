# Mail import external contract gates

## Scope

The Gmail adapter has deterministic MIME fixtures for normal automated tests and separately authorized external Gmail/browser contract gates. No mailbox credential, browser session, forwarding address, verification URL, or token belongs in the repository or normal CI.

## Execution protocol

Normal CI runs `cd backend && ./gradlew test`; tests tagged `live-gmail` are excluded. The separately executable `cd backend && ./gradlew liveGmailTest` task is intentionally strict: it fails if no tagged tests exist.

Task 12 supplies the tagged harness and records its outcomes using the `RedactedGmailEvidence`, `GateStatus`, and `RedactedGateSubresult` records. Authorized operators run the external gates only with approved local credentials using the least-privilege `https://www.googleapis.com/auth/gmail.readonly` scope. The gate must reject credentials with any broader Gmail scope and record only redacted evidence.

Set `MAIL_IMPORT_LIVE_GATE=true`, `MAIL_IMPORT_LIVE_MAILBOX_PROFILE`, and `MAIL_IMPORT_LIVE_SCENARIO` only in the operator's local environment. Release evidence requires `MAIL_IMPORT_LIVE_SCENARIO=all` and fixed ordering: `verification`, `redirect`, `id-authentication`, `epoch-query`, `refresh-after-restart`, then `automatic-forwarding`. A named selector is diagnostic-only and cannot pass the release gate. The optional `MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH` is a hash, never a mailbox address.

The evidence object retains only a SHA-256 message-ID hash, normalized allowed header names (`authentication-results`, `delivered-to`, `from`), normalized authentication outcomes, and a redirect host. It never retains a message body, token, mailbox address, URI, or query string. A release result is valid only when all six top-level records and all five automatic-forwarding subresults are `PASS`; `NOT_EXECUTED` is never a release pass.

## Current gate record

| Gate | Status | Evidence |
| --- | --- | --- |
| Authorized Gmail/browser contract gate | NOT EXECUTED | Task 12 tagged harness is present; no mailbox, browser, or OAuth authorization was used. |
| Forwarded-message routing | NOT EXECUTED | Deterministic fixture only; no external mailbox was accessed. |
| MIME parser malformed-input handling | NOT EXECUTED | Deterministic fixture only; parser behavior is not implemented in this task. |
| MIME parser oversized-part handling | NOT EXECUTED | Deterministic fixture only; parser behavior is not implemented in this task. |

Task 1 establishes no external acceptance result. Task 12 does not create/delete a mailbox or Gmail filter; operator provisioning and cleanup are manual.
