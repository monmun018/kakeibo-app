# Mercari Subject Variant and Parser Contract Design

**Goal:** Accept Mercari payment subject variants such as Android/Google Pay while keeping body validation strict and removing fabricated funding evidence.

## Decisions

- Mercari authenticity checks remain unchanged.
- Existing exact subject mappings remain backward compatible.
- A subject ending in `お支払いがありました` may use the body `取引方法` or `決済方法` as the type discriminator.
- Only known payment methods are mapped. An unknown method remains `UnsupportedMessageType`.
- `Apple Pay` remains `APPLE_PAY_PAYMENT`; `Google Pay` is represented as `GOOGLE_PAY_PAYMENT`.
- A payment must contain at least one parseable funding label among `ポイント`, `残高`, and `クレジット`. Missing individual labels are represented as zero; missing all labels is `ParseFailed`.
- The live forwarding release gate includes the committed Apple Pay type. Google Pay receives deterministic unit coverage until a real authorized live fixture exists.

## Verification

- Add parser tests for Google Pay body-based classification and unknown method rejection.
- Add a regression test proving a body with no funding labels is rejected.
- Keep representative sanitized fixtures in the repository for the new layouts.
- Run the focused Mercari test, the Gmail release-gate tests that do not require live credentials, `spotlessCheck`, and `git diff --check`.
