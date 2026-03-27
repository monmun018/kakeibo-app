## 12. Evolution Roadmap (Phased)

### Phase 1 – MVP

* Single backend app (monolith) running as one deployable service.
* Features:

  * Basic Auth (or Cognito).
  * Transactions, accounts, categories (CRUD).
  * Budgets and monthly summary screen.
* Deployed on AWS with minimal but solid setup.

### Phase 2 – Core Features

* Add:

  * Recurring transactions.
  * Import enhancements (PDF/CSV quality, dedupe UX, category mapping).
  * Improved dashboards.
* Extract Notification Service only if async volume or team boundaries justify it.

### Phase 3 – Advanced Features

* Household sharing with roles.
* Savings goals and advanced analytics.
* Mobile app integration (React Native / others).
* Advanced OCR enhancements (line-item quality, model upgrades, provider tuning) on top of the official receipt OCR baseline spec (`docs/architecture/19-receipt-ocr-official-spec.md`).

### Phase 4 – Scale & Optimization

* Performance tuning, caching strategy, and cost optimization.
* Optional: extract dedicated Reporting/Analytics or Notification services using measured bottlenecks.
* Multi-region and higher availability setups if required.

---
