# Commit Message Policy

## Purpose
- Keep commit history easy to scan, search, and review.
- Make commit intent consistent with branch names and pull request scope.

## Default Format
- Use `<type>(<scope>): <summary>`.
- If the change truly has no meaningful scope, `<type>: <summary>` is allowed.
- Keep everything lowercase except proper nouns or identifiers that must preserve case.
- Use present tense and describe what the commit does, not what it did.
- Keep the summary concise, usually within 72 characters when practical.

## Allowed Types
- `feat`
  - New user-facing capability or materially new system behavior.
- `fix`
  - Bug fix or regression fix.
- `refactor`
  - Structural improvement without intended behavior change.
- `docs`
  - Documentation-only change.
- `chore`
  - Tooling, dependency, config, cleanup, or maintenance work.
- `test`
  - Test-only additions or repairs.
- `perf`
  - Performance improvement.
- `build`
  - Build packaging or dependency-system change.
- `ci`
  - CI workflow or automation change.

## Scope Rules
- Prefer one short scope such as `frontend`, `backend`, `receipt-ocr`, `api`, `docs`, `auth`, or `infra`.
- Use the main delivery surface when one commit touches several areas.
- Do not put ticket IDs or author names in the scope unless the team later adopts that convention explicitly.

## Summary Rules
- Start with a verb such as `add`, `fix`, `align`, `remove`, `rename`, or `refactor`.
- Keep the summary specific enough that the purpose is obvious without opening the diff.
- Do not end the summary with a period.

## Recommended Examples
- `feat(frontend): add budget editor shortcuts`
- `fix(backend): validate jwt settings on startup`
- `refactor(receipt-ocr): simplify audit trail mapping`
- `docs(repo): add commit message policy`
- `chore(infra): align local compose overrides`
- `test(api): cover transaction import validation`

## Avoid
- `update stuff`
- `fix bug`
- `WIP`
- `feat: changes`
- `frontend: update page`
- `docs(repo): Added commit rule.`

## Pull Request Alignment
- Keep commits focused so the PR story reads clearly from top to bottom.
- The main branch `type` should usually align with the dominant commit `type` in the PR.
- Squash or clean up noisy history before merge if intermediate commits no longer describe the final change well.

## Quick Rule
- If you are unsure, start with `feat`, `fix`, `docs`, or `chore`, add one clear scope, and describe the change with a short verb-led summary.
