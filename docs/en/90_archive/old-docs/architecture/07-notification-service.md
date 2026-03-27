## 7. Notification Service

Notification is currently a deferred capability (not a separate runtime service in the monolith-first baseline).

* **Input**: events delivered via SQS.
* **Output**: emails via SES (and potentially push notifications in future).
* **Typical workflows**:

  * Welcome email on user registration.
  * Budget threshold/exceeded alerts.
  * Monthly spending summary (link to app or attached file).
  * Security-related emails (if using custom Auth: password reset, login alerts).

(Mail templates and localization will be defined in a separate Notification Design doc.)

---
