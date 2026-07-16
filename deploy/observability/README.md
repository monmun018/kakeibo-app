# Kakeibo Observability

This stack runs Grafana, Loki, and Grafana Alloy on the production host to inspect Docker container logs for Kakeibo.

## Layout

```text
kakeibo prod host
  |-- kakeibo containers
  |-- Docker daemon
  `-- observability stack
      |-- Grafana
      |-- Loki
      `-- Alloy -> /var/run/docker.sock -> Loki
```

Alloy reads Docker logs through the host Docker socket and forwards logs to Loki. Grafana provisions Loki as the default data source and includes a starter dashboard for Kakeibo container logs.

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
docker compose down
```

Check that Alloy can read the Docker socket:

```bash
docker compose logs alloy
```

Check Loki from inside the Docker network:

```bash
curl http://127.0.0.1:3100/ready
```

Loki binds to localhost by default, so it is reachable from the host but not exposed publicly.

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

## Retention

Loki retention is configured for 14 days in `loki-config.yml`:

```yaml
retention_period: 336h
```

Keep retention short unless the production disk has a dedicated budget for logs.

## Security notes

Alloy mounts `/var/run/docker.sock` read-only. This is still a privileged integration because Docker socket access can expose host-level control paths. Keep this stack restricted to the production host and do not expose Grafana without authentication and network controls.
