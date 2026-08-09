# Mail import external contract gates

## Scope

The Gmail adapter has deterministic MIME fixtures for normal automated tests and separately authorized external Gmail/browser contract gates. No mailbox credential, browser session, forwarding address, verification URL, or token belongs in the repository or normal CI.

## Execution protocol

Normal CI runs `cd backend && ./gradlew test`; tests tagged `live-gmail` are excluded. The separately executable `cd backend && ./gradlew liveGmailTest` task is intentionally strict: it fails if no tagged tests exist.

After Tasks 5, 9, and 10 provide the adapter capabilities, Task 12 supplies the tagged harness and records its outcomes using the `RedactedGmailEvidence`, `GateStatus`, and `RedactedGateSubresult` records. Authorized operators run the external gates only with approved local credentials using the least-privilege `https://www.googleapis.com/auth/gmail.readonly` scope. The gate must reject credentials with any broader Gmail scope and record only redacted evidence.

## Current gate record

| Gate | Status | Evidence |
| --- | --- | --- |
| Authorized Gmail/browser contract gate | NOT EXECUTED | No Task 12 tagged harness exists yet. |
| Forwarded-message routing | NOT EXECUTED | Deterministic fixture only; no external mailbox was accessed. |
| MIME parser malformed-input handling | NOT EXECUTED | Deterministic fixture only; parser behavior is not implemented in this task. |
| MIME parser oversized-part handling | NOT EXECUTED | Deterministic fixture only; parser behavior is not implemented in this task. |

Task 1 establishes no external acceptance result.
