## 9. Security Overview (High-Level)

* **Authentication**

  * JWT-based access (Cognito or custom Auth).
  * Access token short-lived; refresh token longer-lived.

* **API Security Layers**

  1. **Service level (current baseline)**

     * JWT validation and authorization checks in backend.
     * Input validation, parameterized queries, safe deserialization.
     * CORS configured in backend.
  2. **Edge layer (optional when deployed behind gateway)**

     * WAF managed rules (SQLi/XSS/basic bot/rate limiting).
     * API Gateway authorizer/request size/rate controls.

* **Data Protection**

  * At rest: PostgreSQL encryption in managed environments; S3 encryption when object storage is used.
  * In transit: TLS for public environments.
  * Secrets: env vars locally; Secrets Manager / Parameter Store in cloud.

(Detailed threat modeling & security checklist will be created separately.)

---
