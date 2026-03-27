## 11. Deployment & CI/CD (Summary)

* **Repos & Environments**

  * Git hosting (GitHub/CodeCommit).
  * Environments: dev, staging, production.
* **Runtime model**

  * One backend artifact/container (Spring Boot monolith).
  * One frontend artifact (Next.js build).
* **Pipeline (simplified view)**

  * Build & unit tests (backend + frontend).
  * Docker image build → ECR.
  * Deploy backend monolith to staging runtime (e.g., ECS Fargate).
  * Smoke/E2E tests in staging.
  * Manual approval.
  * Blue/green or rolling deployment to production.
  * Frontend publish and optional CloudFront invalidation.

(Detailed pipeline configuration and test strategy in CI/CD Design doc.)

---
