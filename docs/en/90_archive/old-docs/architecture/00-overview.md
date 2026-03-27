# Web Household Budget App – Architecture Specification (Revised)

> Scope: High-level architecture & service design.  
> Detailed DB schema and JSON response formats will be defined in separate design documents.

---

## 0. Goals & Scope

A web-based **Household Budget App (Web 家計簿)** with:

- Clean, maintainable architecture, easy to evolve.
- Deployable and scalable on AWS.
- Clear separation of concerns (Auth, Ledger, Notifications), with monolith-first runtime today.
- Support for:
  - Income/expense tracking.
  - Multiple accounts & categories.
  - Budgets & recurring transactions.
  - Household sharing (multi-user).
- Future-friendly:
  - PWA + offline support.
  - Multi-language (JA/VI/EN).
  - Potential mobile apps later.

---
