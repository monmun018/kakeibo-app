# Prometheus And Node Exporter Observability Design

## Goal

Extend the production `kakeibo-observability` Compose project with Prometheus
and a containerized node_exporter so Grafana can show both VM-level metrics and
Kakeibo backend metrics alongside the existing Loki logs.

## Current Production Baseline

- The application Compose project is `kakeibo` and its default network is
  `kakeibo_default`.
- The observability Compose project is `kakeibo-observability` and currently
  runs Grafana 13.1.0, Loki 3.7.0, and Alloy 1.17.0.
- Grafana remains tunnel-only at `http://192.168.1.9:3001/`; it has no public
  Nginx route.
- The backend already includes Spring Boot Actuator and the Micrometer
  Prometheus registry. It exposes `health` and `prometheus`, but Spring Security
  does not yet permit anonymous access to `/actuator/prometheus`.
- Backend production logs are JSON on stdout and are already collected by Alloy
  into Loki.

## Scope

### In scope

- Add Prometheus `3.12.0` and node_exporter `1.11.1` containers to
  `deploy/observability/docker-compose.yml`.
- Collect VM CPU, memory, load, filesystem, disk I/O, network, pressure, and
  uptime metrics from the production host.
- Scrape Kakeibo backend Actuator metrics over the private application Docker
  network.
- Provision a Prometheus Grafana datasource.
- Vendor and provision Grafana dashboard ID `1860`, Node Exporter Full, with its
  datasource references normalized to the provisioned Prometheus UID.
- Replace the starter backend log dashboard with a polished Kakeibo backend
  dashboard that combines Prometheus metrics and Loki JSON logs.
- Add automated configuration, security, metrics, and dashboard validation.
- Deploy without deleting or replacing the existing Grafana, Loki, Alloy, or
  application data volumes.

### Out of scope

- cAdvisor and per-container resource metrics.
- Alertmanager, outbound email, Slack, or webhook notifications.
- Distributed tracing.
- Public Prometheus, node_exporter, Loki, or Grafana endpoints.
- Changing the existing 14-day Loki retention policy.

## Architecture

The observability project will contain five independently managed services:

```text
node_exporter ----\
                   -> Prometheus ----\
backend ----------/                   \
                                        -> Grafana
Docker logs -> Alloy -> Loki ----------/
```

Prometheus and node_exporter remain separate containers. This keeps image
upgrades, health checks, restarts, and failure isolation independent. Grafana
queries Prometheus for metrics and Loki for logs.

### Docker networks

Prometheus joins three networks:

1. The normal `kakeibo-observability` default network to serve Grafana.
2. The external application network, configurable as
   `${KAKEIBO_APP_NETWORK:-kakeibo_default}`, to resolve `backend:8080`.
3. A dedicated `metrics_host` bridge using subnet `172.30.0.0/24` and gateway
   `172.30.0.1`.

The `metrics_host` subnet is currently unused on the production VM. Deployment
must fail before mutation if a preflight Docker network check finds an overlap.

node_exporter uses the host PID and network namespaces so it measures the VM,
not its own container. It mounts the host root filesystem read-only at `/host`
and uses `--path.rootfs=/host`. It listens only on
`172.30.0.1:9100`, the dedicated bridge gateway. It does not publish a Docker
port and does not listen on the VM's public or LAN interfaces.

Prometheus reaches node_exporter at `172.30.0.1:9100`. Prometheus itself binds
its maintenance endpoint to host loopback at `127.0.0.1:9090`; Grafana uses the
internal URL `http://prometheus:9090`.

## Prometheus Configuration

Prometheus uses a checked-in `prometheus.yml` with these jobs:

- `job_name: node`
  - target: `172.30.0.1:9100`
  - used by Node Exporter Full dashboard ID 1860
- `job_name: kakeibo-backend`
  - target: `backend:8080`
  - metrics path: `/actuator/prometheus`

The global scrape interval is 15 seconds and the evaluation interval is 15
seconds. Prometheus stores data in a named `prometheus_data` volume and starts
with both `--storage.tsdb.retention.time=15d` and
`--storage.tsdb.retention.size=5GB`. The size limit protects the production
root disk if series volume grows unexpectedly.

## Backend Metrics And Security

Spring Security will permit anonymous access only to the exact
`/actuator/prometheus` endpoint. The backend still has no host-published port,
so the endpoint is reachable only by containers attached to
`kakeibo_default`.

HTTP server histogram publishing will be enabled for `http.server.requests` so
Prometheus can compute p95 latency with `histogram_quantile`. Existing JVM,
process, system, HTTP, receipt OCR, and `kakeibo_mutation_*` metrics remain
unchanged.

The request completion logger will continue skipping `/actuator/health` and
will also skip `/actuator/prometheus` to prevent a scrape-generated log entry
every 15 seconds.

## Grafana Provisioning

### Datasources

- Loki remains the default datasource with UID `loki`.
- Prometheus is added with UID `prometheus`, URL
  `http://prometheus:9090`, proxy access, and `editable: false`.

### Kakeibo VM dashboard

The repository will vendor a reviewed JSON snapshot of Grafana dashboard ID
1860, Node Exporter Full. The snapshot is normalized to UID `prometheus` and
stored under `deploy/observability/grafana/dashboards/`. Production startup does
not download dashboard content from the internet.

This dashboard covers VM CPU, memory, load, pressure, filesystem usage, disk
I/O, network traffic, uptime, and node_exporter scrape health. Panels that
require optional collectors not enabled by this deployment are removed rather
than left permanently empty. The deployment enables `interrupts`, `processes`,
`systemd`, and `tcpstat` because the selected Node Exporter Full revision uses
them.

### Kakeibo Backend dashboard

The backend dashboard uses Prometheus for:

- service availability from `up{job="kakeibo-backend"}`;
- request rate;
- HTTP 5xx percentage;
- p95 HTTP latency;
- HTTP status distribution;
- JVM heap, threads, and garbage collection;
- Kakeibo mutation success, error, and duration metrics.

It uses Loki for:

- log volume by level;
- recent `ERROR` and `WARN` JSON log entries;
- searchable backend JSON logs with level and free-text/request-ID variables.

Loki queries are restricted to `{container="kakeibo-backend"}` before applying
`| json | __error__ = ""`. Broad mixed-container streams never use `| json`.

The service availability stat turns red when Prometheus reports `up=0`.
Missing data is displayed explicitly; it is not coerced to a healthy value.
Metrics and logs remain independent, so a Loki failure does not hide Prometheus
health data and a Prometheus failure does not prevent log inspection.

## Failure Handling And Operations

- All five observability services use `restart: unless-stopped`.
- Prometheus waits for no application startup dependency; target health is
  represented by its normal `up` metric.
- Grafana depends on both Loki and Prometheus for startup ordering, while each
  datasource remains independently queryable.
- node_exporter receives no Docker socket and mounts the host filesystem
  read-only.
- Existing named volumes are preserved. Deployment must never use
  `docker compose down --volumes`.
- Rollback recreates only Prometheus, node_exporter, and Grafana from the
  previous observability configuration. The existing Loki and Alloy services
  and volumes remain untouched.

## Validation

### Repository validation

- `docker compose -f deploy/observability/docker-compose.yml config -q`
- `promtool check config` against the checked-in `prometheus.yml`
- JSON parse checks for every provisioned dashboard
- YAML parse checks for Compose, Prometheus, and Grafana provisioning files
- backend regression test proving anonymous access to
  `/actuator/prometheus` succeeds while unrelated protected routes still return
  unauthorized
- backend metrics regression test proving HTTP histogram buckets are exported
- dashboard query assertions for the provisioned datasource UIDs, node job,
  backend job, and backend-only Loki JSON selector

### Production validation

- Confirm `172.30.0.0/24` does not overlap an existing Docker network before
  deploying.
- Confirm Prometheus targets `node` and `kakeibo-backend` are both `UP`.
- Confirm `curl http://127.0.0.1:9090/-/ready` returns ready on the VM.
- Confirm no listener for ports 9090 or 9100 exists on the VM's public or LAN
  addresses.
- Confirm Grafana reports both Loki and Prometheus datasources healthy.
- Confirm Node Exporter Full shows VM CPU, memory, disk, and network data.
- Confirm Kakeibo Backend shows HTTP/JVM metrics and live JSON logs.
- Confirm the existing application HTTPS endpoint, Loki readiness, Grafana
  database health, and tunnel-only Grafana access remain healthy.

## Deployment Sequence

1. Validate repository configuration and backend tests.
2. Build and publish the backend image through the Jenkins-owned release flow.
3. Back up the live observability configuration and record existing volume
   names and container health.
4. Run the Docker network overlap preflight.
5. Stage the observability configuration without replacing `.env` secrets.
6. Deploy the compatible backend image and recreate only the backend service.
7. Create Prometheus and node_exporter, then recreate Grafana to load datasource
   and dashboard provisioning.
8. Run all production validation checks.
9. Leave Grafana tunnel access at `http://192.168.1.9:3001/` unchanged.
