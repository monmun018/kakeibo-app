# Kakeibo Observability

This stack runs Grafana, Prometheus, node_exporter, Loki, and Grafana Alloy on
the production host. It provides VM metrics, Spring backend metrics, and Docker
container logs without exposing observability endpoints publicly.

## Layout

```text
kakeibo prod host
  |-- kakeibo containers
  |-- Docker daemon
  `-- observability stack
      |-- Grafana <- Prometheus <- node_exporter (VM metrics)
      |                 `------ <- Spring Actuator (backend metrics)
      `-- Grafana <- Loki <- Alloy <- /var/run/docker.sock (Docker logs)
```

Prometheus scrapes node_exporter and `/actuator/prometheus` every 15 seconds.
Alloy reads Docker logs through the host Docker socket and forwards them to
Loki. Grafana provisions both datasources and loads two dashboards:

- `Kakeibo VM / Node Exporter`: dashboard 1860 revision 45, vendored in Git.
- `Kakeibo Backend`: HTTP, JVM, mutation metrics, and backend JSON logs.

The app and observability projects remain separate. Prometheus joins the
external `kakeibo_default` network only to scrape `backend:8080`.

## Deploy

Jenkins copies this directory to the production runtime tree. Run the stack
from the consolidated host location, not from a source checkout:

```bash
cd /opt/kakeibo/observability
cp .env.example .env
vi .env
docker compose up -d
```

Set a real `GRAFANA_ADMIN_PASSWORD` before starting the stack.
Set `GRAFANA_ROOT_URL` to the tunnel URL with a trailing slash. Grafana
bootstraps the `mao.daoquy` administrator only when its database is created for
the first time.

```dotenv
# /opt/kakeibo/observability/.env
GRAFANA_ROOT_URL=http://192.168.1.9:3001/
KAKEIBO_APP_NETWORK=kakeibo_default
```

The application stack remains at `/opt/kakeibo/docker-compose.prod.yml`, while
its Nginx configuration and host-only certificates live at
`/opt/kakeibo/deploy/nginx` and `/opt/kakeibo/runtime/tls`. Keeping both Compose
projects under `/opt/kakeibo` avoids coupling production runtime state to a Git
checkout while preserving the existing observability project and named volumes.

## Access

Grafana has no public Nginx route and binds to localhost on the production host:

```text
127.0.0.1:3001 -> grafana:3000
```

In Portainer, start `kakeibo-grafana-tunnel`, wait until it is healthy, open
`http://192.168.1.9:3001/`, and stop the container when finished.

## Useful commands

```bash
docker compose ps
docker compose logs -f grafana
docker compose logs -f loki
docker compose logs -f alloy
docker compose logs -f prometheus
docker compose logs -f node-exporter
```

Never use `docker compose down --volumes`; the named volumes contain Grafana,
Loki, Alloy, and Prometheus state.

## Jenkins production control

The manual Jenkins job `kakeibo-prod-observability-deploy` controls this stack
independently from the application deploy job. Its default action is `status`;
the other actions are `deploy` and `restart`.

Jenkins keeps the non-secret deployment bundle at
`/var/jenkins_home/kakeibo-observability-source` with a `REVISION` marker.
`deploy` creates a recoverable backup under
`/opt/kakeibo/backups/jenkins-observability-<UTC timestamp>` before syncing the
bundle. The production `.env` and Docker volumes remain production-only and
are never included in the Jenkins source bundle.

Check that Alloy can read the Docker socket:

```bash
docker compose logs alloy
```

Check Loki from inside the Docker network:

```bash
curl http://127.0.0.1:3100/ready
```

Loki binds to localhost by default, so it is reachable from the host but not exposed publicly.

Check Prometheus readiness and scrape targets:

```bash
curl http://127.0.0.1:9090/-/ready
curl -s http://127.0.0.1:9090/api/v1/targets \
  | jq '.data.activeTargets[] | {job: .labels.job, health, lastError}'
```

Prometheus binds to `127.0.0.1:9090`. node_exporter uses the host PID and
network namespaces but listens only on the dedicated metrics bridge gateway
`172.30.0.1:9100`; neither port is available on public or LAN interfaces.

Before deployment, abort if the dedicated subnet overlaps another Docker
network. The observability bridge itself is ignored so repeat deployments are
safe:

```bash
docker network inspect $(docker network ls -q) \
  --format '{{range .IPAM.Config}}{{$.Name}} {{.Subnet}}{{println}}{{end}}' \
  | python3 ./check-network-overlap.py 172.30.0.0/24 \
      --ignore-name kakeibo-observability_metrics_host
```

## Labels

Alloy keeps containers named `kakeibo-*` and `observability-*`. Logs are labeled with:

- `stack="kakeibo"`
- `env="prod"`
- `job="docker"`
- `host="kakeibo-prod"`
- `container="<container-name>"`
- `service="<container name without kakeibo- prefix>"`

Example LogQL:

```logql
{stack="kakeibo"}
{container="kakeibo-backend"} | json | level = "ERROR"
{service="backend"} | json | requestId = "replace-with-request-id"
```

Use `| json` only on containers that emit JSON logs. The backend `prod` Logback profile writes JSON to stdout with fields such as `level`, `logger`, `message`, `requestId`, `httpMethod`, `httpPath`, and authentication MDC values. Loki labels should stay low-cardinality; request-specific fields stay inside the JSON log body and are parsed at query time with `| json`.

## Metrics

Prometheus uses stable scrape jobs:

- `node` -> `172.30.0.1:9100`
- `kakeibo-backend` -> `backend:8080/actuator/prometheus`

node_exporter also enables the `interrupts`, `processes`, `systemd`, and
`tcpstat` collectors required by the provisioned Node Exporter Full panels.

The backend publishes HTTP histogram buckets for p95 latency in addition to
standard JVM/process metrics and Kakeibo mutation/receipt metrics.

## Retention

Loki retention is configured for 14 days in `loki-config.yml`:

```yaml
retention_period: 336h
```

Keep retention short unless the production disk has a dedicated budget for logs.

Prometheus is limited by both time and size:

```text
15d and 5GB
```

## Security notes

Alloy mounts `/var/run/docker.sock` read-only. node_exporter mounts `/` at
`/host` read-only and joins the host PID/network namespaces so that it measures
the VM instead of its own container. Both are privileged integrations even
with read-only mounts. Keep the stack restricted to the production host, keep
Grafana tunnel-only, and verify with `ss -lnt` that ports 9090 and 9100 do not
listen on `0.0.0.0` or `[::]`.

cAdvisor, Alertmanager, outbound notifications, and distributed tracing are
deliberately outside this basic deployment.
