# Task 5 Report: bounded Gmail inbox adapter and safe MIME decoder

## Status

Implemented and committed as `1d593e2f5eed280a9896888ddd0ba755bf3dadc9` (`feat(mail-import): add bounded gmail inbox adapter`).

## RED / GREEN evidence

- RED: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest' --tests '*GmailMimeDecoderTest'` failed at test compilation because `GmailInboxAdapter` and `GmailMimeDecoder` did not exist.
- GREEN: the same focused command passed after the adapter and decoder were implemented.
- Verification: `cd backend && ./gradlew spotlessApply`, `./gradlew spotlessCheck`, and `git diff --check` passed.

## Limits, batching, and security evidence

- Gmail list queries are exactly `deliveredto:<alias> after:<epoch> before:<epoch>` and request at most 100 message IDs.
- Metadata is loaded before RAW. RAW reads require cached eligible metadata, are bounded to 50 IDs, reject metadata or RAW estimates above 1 MiB, and recheck delivery recipient plus the stored internal window when the ID came from search.
- MIME text is limited to 256 KiB before materialization. The decoder prefers `text/plain`, derives a stripped-text HTML fallback, ignores attachments and does not resolve remote content.
- Fingerprints are SHA-256 over the bounded raw source and are computed once when a raw message is materialized. Gmail SDK and Jakarta Mail objects remain in infrastructure.
- OAuth construction uses configuration values only and scopes credentials to `gmail.readonly`. The adapter records `list`, `metadata`, and `raw`; credential refresh listeners record `refresh`, all with success/failure outcomes. Failures are typed as permanent or retryable without logging tokens, recipient addresses, bodies, or URLs.

## Self-review / concerns

The tests use only mocked Gmail transport and synthetic MIME values; no live Gmail call or acceptance claim was made. Gmail refresh outcomes are emitted by the Google credential lifecycle; detailed refresh latency depends on Google client lifecycle hooks and remains a runtime-observability follow-up. GoogleCredential remains deprecated in the selected Google client dependency, so a future dependency upgrade should move this factory to its supported replacement.

## Fix round 1/5: MIME and refresh metric bounds

Committed as `9049b9176ee01f7c1a5b56170529b4f6a37b5c59` (`feat(mail-import): add bounded gmail inbox adapter`).

Changed `GmailMimeDecoder`, `GmailOAuthClientFactory`, `GmailMimeDecoderTest`, and added `GmailOAuthClientFactoryTest`.

- RED: `cd backend && ./gradlew test --tests '*GmailMimeDecoderTest'` failed three new boundaries: a 300 KiB raw RFC822 source with a small text body, a source just below 1 MiB, and a decoded text part just below 256 KiB. This confirmed the decoder had incorrectly applied the text cap to the whole raw source.
- GREEN: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest' --tests '*GmailMimeDecoderTest' --tests '*GmailOAuthClientFactoryTest'` passed.
- Formatting: `cd backend && ./gradlew spotlessApply`, `./gradlew spotlessCheck`, and `git diff --check` passed.

The decoder now permits RFC822 source through 1 MiB, parses only multipart structure with `getContent`, skips attachments before any body access, and streams each text part through a 256 KiB plus-one overflow check before creating a UTF-8 String. Refresh callbacks record paired `refresh` success/failure counters and the required duration timer. Tests remain synthetic/mock-only; no live Gmail call was made. Remaining concern: refresh timer measures callback handling rather than an HTTP refresh round trip because the Google credential listener API exposes only completion callbacks.

## Fix round 2/5: streaming Base64 and actual refresh timing

Committed as `dcf7039a301fc094c5d70944d809806391e0929e`.

RED coverage added padded Base64 at the 1 MiB raw cap and cap plus one; the earlier whole-array decode path was unsafe for padded input. GREEN: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest' --tests '*GmailMimeDecoderTest'` and `./gradlew spotlessCheck` passed. Changed `GmailMimeDecoder`, `GmailOAuthClientFactory`, and `GmailMimeDecoderTest`. URL Base64 now streams into capped accumulators, and the timer/counter pair wraps `executeRefreshToken()` rather than a completion callback. No live Gmail calls were made.

## Fix round 4/5: bounded partitions and complete transport observability

Changed `GmailInboxAdapter`, `GmailOAuthClientFactory`, `GmailInboxAdapterTest`,
`GmailMimeDecoderTest`, and `GmailOAuthClientFactoryTest`. The verified code commit is
`e194eadbf456e5ccfd9b11ee4ad7ee526e9e73fd` (`fix(mail-import): partition gmail request batches`).

- RED: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest.rawBatchMaterializesAtMostFiftyEligibleMessages'` failed with `AssertionError` because 51 requested IDs were truncated to 50. The adapter used `limit(50)` instead of partitioning the input.
- GREEN: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest' --tests '*GmailMimeDecoderTest' --tests '*GmailOAuthClientFactoryTest'` passed with 15 tests: adapter 6, decoder 6, OAuth factory 3. `./gradlew spotlessCheck` and `git diff --check` also passed.

The adapter now preserves every non-null requested ID while separating work into chunks of at most 50. Tests verify all 51 exact IDs are requested for metadata and RAW, a >1 MiB metadata response for the same searched ID never triggers RAW, and recipient mismatch plus timestamps on either side of the fixed window never trigger RAW. Real adapter calls assert the exact counter and timer names/tags for list, metadata, and raw success/failure paths. MIME coverage asserts padded and unpadded raw input at exactly 1 MiB and at +1 byte, plus text at exactly 256 KiB and at +1 byte. The OAuth test uses only the explicit `gmail.readonly` scope and a loopback token endpoint to exercise actual refresh success/failure counter and timer behavior without a live Gmail call.

Concern: Gmail's Java client issues one message request per ID; the 50-item boundary is enforced as an adapter work partition, rather than Gmail HTTP multipart batch RPC. No recipient, MIME body, URL, or token is used as a metric tag.
