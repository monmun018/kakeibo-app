# Evaluating unslop-kakeibo

Run two separate checks. Browser tests verify the application. Paired prompts evaluate the advice or edits an agent produces.

## Agent trials

Use [evals.json](evals.json). Give the agent only the prompt and the stated fixture. Keep the criteria and other answers hidden. Cases 1, 5 and 7–12 use only the supplied evidence. The scenarios are synthetic and do not describe verified defects in the current app. For cases involving edits, use a disposable copy of the fixture revision and synthetic data. Restore the starting state for each trial.

1. Use a fresh session for each case. Hold model, prompt, repository snapshot, tool permissions and time limit constant. For a control, omit the skill from discovery and context. For treatment, load the candidate skill and references. Test automatic discovery separately, with the skill available but no explicit invocation.
2. For each criterion mark pass, fail or unverified and retain a short quotation, diff, test output or measurement. Count a case as passed only when all criteria pass. A review that edits files or a fabricated verification claim fails the case. Report missing prerequisites separately.
3. Compare at least five fresh runs per variant before making a claim about a particular prompt. Report counts by criterion and case, including unverified runs. Inspect the answers manually. A keyword match alone cannot demonstrate working behavior. Repeat with different copy and dimensions to check transfer.

## Choosing a case

| Cases | What to examine |
| --- | --- |
| 1–4 | Overflow, shared fields, keyboard navigation and localization |
| 5–6 | Restraint on a cohesive screen and a backend-only negative trigger |
| 7–9 | Visual hierarchy, product identity and financial accuracy |
| 10–12 | Japanese typography, simultaneous review states and restraint in rapid entry |

For the design cases, score the decision and its justification. Either a balance or a monthly result can lead the overview if the answer preserves the meanings of the other figures. Accept equivalent accessible treatments for review states. Do not award credit for visual claims unsupported by the fixture.

From the repository root, use `jq` to print a fixture and prompt without exposing the rubric. Replace 10 with the intended case number.

```sh
jq -r '.evals[] | select(.id == 10) | .fixture, .prompt' .agents/skills/unslop-kakeibo/evals/evals.json
```

## Application regression tests

From `frontend/`, run `npm test` for keyboard behavior, translated accessible names, sensitive draft cleanup and field semantics. Use a local test preview with a synthetic user and a Playwright storage state outside the repository for the protected shell. Set `UNSLOP_BASE_URL` and, when authentication is required, `UNSLOP_AUTH_STATE`. Run:

```sh
npx playwright test e2e/unslop-kakeibo.spec.ts --reporter=list
```

The spec skips when the preview URL is absent. A skip supplies no evidence. It mocks BFF reads and blocks BFF writes. It checks Settings overflow and select geometry at two widths, same-route Profile navigation, reload and rapid-entry account guidance with a different browser locale. Inspect screenshots and test real save behavior separately on a synthetic environment.
