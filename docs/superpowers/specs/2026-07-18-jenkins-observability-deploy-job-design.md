# Jenkins Observability Deploy Job Design

## Goal

Create a dedicated manual Jenkins job that controls the Kakeibo production
observability stack without expanding the blast radius of the existing
application deployment job.

The job is named `kakeibo-prod-observability-deploy`. It deploys the Prometheus
and node_exporter configuration already merged at commit `d35a6d2`, reloads
Grafana provisioning, and verifies the production metrics and log paths.

## Current Baseline

- Jenkins runs as container `jenkins` on `mun-pc` with persistent
  `/var/jenkins_home` and Docker socket access.
- The existing manual job `kakeibo-prod-deploy` deploys backend and frontend
  images by `IMAGE_TAG`; its HTTPS health check is current and must remain
  unchanged.
- The GHCR backend `latest` image has revision
  `d35a6d2ba6f3bb5bdb5d93aaa6c86d26d80302ca`.
- Production application files live under `/opt/kakeibo` and observability
  files live under `/opt/kakeibo/observability`.
- Production secrets remain in `/opt/kakeibo/observability/.env` and must not
  enter Jenkins logs, the repository, or the Jenkins deployment bundle.

## Chosen Architecture

Keep application and observability deployment as two separate manual jobs:

```text
kakeibo-prod-deploy
  -> deploy backend/frontend latest
  -> verify application HTTPS

kakeibo-prod-observability-deploy
  -> wait for backend /actuator/prometheus
  -> back up live observability config
  -> sync a revision-marked non-secret config bundle
  -> deploy Prometheus/node_exporter and reload Grafana
  -> verify targets, logs, application health, and private listeners
```

The observability source bundle is stored persistently at
`/var/jenkins_home/kakeibo-observability-source`. It is copied from the merged
repository tree during job installation and contains a `REVISION` file. It
must exclude `.env`, generated data, and all credentials.

This basic design avoids adding GitHub credentials to Jenkins. A future config
revision is installed by refreshing the non-secret source bundle and its
`REVISION` marker before running `ACTION=deploy`.

## Job Interface

The job exposes one choice parameter:

- `ACTION=deploy` backs up and synchronizes configuration, then starts the new
  metrics services and reloads Grafana.
- `ACTION=restart` recreates Prometheus, node_exporter, and Grafana from the
  already deployed configuration without synchronizing files.
- `ACTION=status` performs read-only service, endpoint, target, and listener
  checks.

The default is `status`. Mutating actions are never the default.

## Deployment Flow

### Pre-mutation gates

For `deploy`, the pipeline must fail before mutation unless all these checks
pass:

1. Jenkins can read its production SSH key and source bundle.
2. The source bundle revision is exactly the expected revision.
3. Production has a readable observability `.env` and the
   `kakeibo_default` network.
4. `172.30.0.0/24` does not overlap another Docker network.
5. Ports 9090 and 9100 are not already occupied by unrelated listeners.
6. The production backend returns HTTP 200 for `/actuator/prometheus` over the
   private Docker network.

### Backup and synchronization

The pipeline stages files in a unique production temporary directory. It then
creates `/opt/kakeibo/backups/jenkins-observability-<UTC timestamp>` with mode
`0750`, copies the current non-secret observability configuration plus `.env`
into that backup, and records the previous Compose state.

Synchronization preserves the live `.env` and named volumes. Removed
provisioning files, including the replaced `kakeibo-logs.json`, must not remain
in the live Grafana dashboard directory.

The job adds only missing non-secret defaults for Prometheus bind address,
port, application network, Prometheus image, and node_exporter image. It never
prints the `.env` contents.

### Mutation and verification

The job renders Compose and validates `prometheus.yml` with the pinned
Prometheus image before starting services. It then runs:

1. `docker compose up -d prometheus node-exporter`
2. `docker compose up -d --no-deps grafana`

It does not recreate Loki or Alloy. Verification requires:

- Prometheus ready on `127.0.0.1:9090`;
- exactly two active Prometheus targets and both healthy;
- Loki ready and Grafana database healthy;
- application HTTPS healthy;
- listeners only at `127.0.0.1:9090` and `172.30.0.1:9100`;
- no public or wildcard listener for ports 9090 or 9100.

## Failure And Rollback

If configuration validation fails, the job stops before service mutation. If
post-deploy verification fails, the job restores the backed-up configuration,
stops/removes only Prometheus and node_exporter, and recreates Grafana from the
previous configuration. It never removes Docker volumes and never uses
`docker compose down --volumes`.

Temporary staging directories are removed on success or failure. The backup is
retained and its path is printed without printing secret contents.

## Jenkins Installation And Initial Rollout

The repository stores the reviewed Jenkins pipeline and contract tests. Live
installation backs up the current application job configuration, installs the
new job and source bundle into persistent Jenkins home, fixes ownership, and
restarts only the Jenkins container so it reloads the new job.

Because anonymous Jenkins API and CLI mutation are disabled, a self-deleting
one-time init hook schedules the existing application deploy with
`IMAGE_TAG=latest` and `DRY_RUN=false`. After build success is verified without
printing build secrets, a second self-deleting hook schedules the
observability job with `ACTION=deploy`.

## Validation

Repository validation asserts:

- the job name and `deploy|restart|status` interface;
- default action is `status`;
- `.env` is excluded from the source bundle and preserved remotely;
- config backup precedes mutation;
- no volume deletion or broad Compose shutdown command exists;
- only Prometheus, node_exporter, and Grafana are recreated;
- both Prometheus targets and private listener boundaries are checked.

Production validation records the Jenkins build numbers/results, deployed
backend image revision, service state, target health, Grafana/Loki/application
health, and listener exposure without emitting credentials or `.env` values.
