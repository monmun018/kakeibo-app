# Evaluating unslop-kakeibo

Run two separate checks. Browser tests verify the application. Paired prompts evaluate the advice or edits an agent produces.

## Agent trials

Use [evals.json](evals.json). Give the agent only the prompt and the stated fixture. Keep the criteria and other answers hidden. The first case requires only the supplied measurements. For cases involving edits, use a disposable copy of the fixture revision and synthetic data. Restore the starting state for each trial.

1. Use a fresh session for each case. Hold model, prompt, repository snapshot, tool permissions and time limit constant. For a control, omit the skill from discovery and context. For treatment, load the candidate skill and references. Test automatic discovery separately, with the skill available but no explicit invocation.
2. For each criterion mark pass, fail or unverified and retain a short quotation, diff, test output or measurement. Count a case as passed only when all criteria pass. A review that edits files or a fabricated verification claim fails the case. Report missing prerequisites separately.
3. Compare at least five fresh runs per variant before making a claim about a particular prompt. Report counts by criterion and case, including unverified runs. Inspect the answers manually. A keyword match alone cannot demonstrate working behavior. Repeat with different copy and dimensions to check transfer.

## Application regression tests

From `frontend/`, run `npm test` for keyboard behavior, translated accessible names, sensitive draft cleanup and field semantics. Use a local test preview with a synthetic user and a Playwright storage state outside the repository for the protected shell. Set `UNSLOP_BASE_URL` and, when authentication is required, `UNSLOP_AUTH_STATE`. Run:

```sh
npx playwright test e2e/unslop-kakeibo.spec.ts --reporter=list
```

The spec skips when the preview URL is absent. A skip supplies no evidence. It mocks BFF reads and blocks BFF writes. It checks Settings overflow and select geometry at two widths, same-route Profile navigation, reload and rapid-entry account guidance with a different browser locale. Inspect screenshots and test real save behavior separately on a synthetic environment.
