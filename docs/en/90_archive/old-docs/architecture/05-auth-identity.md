## 5. Auth / Identity (Monolith-first)

Auth currently runs inside the same Spring Boot backend as ledger/reporting. The service-split model is optional for future scale.

### Option A – AWS Cognito (Recommended for fast production)

* User Pool for:

  * Registration, login, MFA (optional).
  * Password reset, email verification.
* JWT tokens (ID token, access token) validated by:

  * Backend and/or API Gateway Cognito Authorizer (if API Gateway is introduced).
* User identifiers:

  * `sub` as main user ID.
  * Custom attributes for tenant/household if needed.

### Option B – Custom Auth Module (Spring Boot, current)

* Exposes endpoints (examples, not exhaustive):

  * `POST /auth/register`
  * `POST /auth/login`
  * `POST /auth/refresh`
  * `POST /auth/logout`
  * `POST /auth/forgot-password`
  * `POST /auth/reset-password`
  * `GET /auth/me`
* Manages:

  * Password hashing (BCrypt).
  * Access tokens (JWT) and refresh tokens.
  * Household and membership:

    * Household owner, admin, member, viewer roles.
* **App DB** stores auth data:

  * Users (credentials & basic metadata).
  * Households.
  * Household members & roles.
  * Refresh tokens / sessions.

(Ledger/reporting use the same user identity inside the monolith.)

---
