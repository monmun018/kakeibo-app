## 10. Observability & Monitoring (High-Level)

* **Logging**

  * JSON logs with fields like `timestamp`, `service`, `level`, `traceId`, `userId`, `action`.
  * Current: logs to stdout (structured JSON) from backend.
  * Target on AWS: centralized in CloudWatch Logs, optional archive to S3.

* **Metrics**

  * Application-level:

    * Request count, error rate, latency per endpoint.
  * Infrastructure:

    * CPU/memory for runtime environment, DB connections.
  * Business:

    * Transactions per user/day, active users, budget compliance, etc.

* **Tracing**

  * Current: request correlation via trace/request IDs in logs.
  * Optional on AWS: X-Ray/OpenTelemetry tracing.

* **Alerts**

  * Error rate spikes (5xx).
  * P95 latency above threshold.
  * Resource exhaustion (DB connections, CPU/memory, etc.).

(Exact metric definitions and alarm thresholds will be defined in a Monitoring/SLI-SLO document.)

---
