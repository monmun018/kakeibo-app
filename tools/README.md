# Kakeibo Ops

`tools/` is the canonical home for repository-local operations tooling, packaged as `kakeibo_ops`.

The package is designed for two jobs:
- local developer workflows such as env bootstrapping, compose control, and health checks
- production operator workflows such as image publishing and one-shot VM release

## Entry Points
- installed command: `kakeiboctl`
- module mode: `PYTHONPATH=tools/src python3 -m kakeibo_ops`

Install in editable mode:

```bash
python3 -m pip install -e tools
```

Verify:

```bash
kakeiboctl --help
```

## Layout

```text
tools/
├── pyproject.toml
├── README.md
├── deploy.targets.yaml
├── templates/
├── tests/
└── src/
    └── kakeibo_ops/
        ├── cli.py
        ├── config.py
        ├── output.py
        ├── repo.py
        ├── commands/
        └── ops/
```

## Design
- `commands/` is the CLI adapter layer built on `argparse`.
- `ops/` contains reusable operational helpers such as image publishing, release env rendering, SSH/rsync sync, remote compose execution, and systemd rendering.
- `config.py` resolves repository paths and deploy target YAML.
- `output.py` formats console output into readable steps and command lines.
- `templates/` stores env and systemd templates rendered by the tool.

## Command Groups
- `env`: initialize local `.env.prod` from template
- `compose`: local Docker Compose lifecycle helpers
- `image`: build, push, or publish OCI images
- `deploy`: remote VM bootstrap, sync, restart, and one-shot release
- `release`: generate release env files with immutable image refs
- `service`: render or install systemd units
- `health`: check backend health endpoints
- `ocr`: ping OCR service health

## Local Development
Initialize local production-style env:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops env init
```

Run the local stack:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops compose up
PYTHONPATH=tools/src python3 -m kakeibo_ops compose status
PYTHONPATH=tools/src python3 -m kakeibo_ops compose logs
PYTHONPATH=tools/src python3 -m kakeibo_ops compose down
```

Check service health:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops health check
PYTHONPATH=tools/src python3 -m kakeibo_ops ocr ping
```

Backend IDE debug mode:

- Use [`docker-compose.backend-debug.yml`](/home/mun/dev/kakeibo-app/docker-compose.backend-debug.yml) when `frontend` should stay in Docker but `backend` should run from IntelliJ or another local IDE on `localhost:8080`.
- The same compose file now also starts a local OCR service on `http://localhost:8000` for receipt OCR debugging.
- Start the supporting services with:

```bash
docker compose -f docker-compose.backend-debug.yml up --build -d
```

- In the backend IDE run configuration, set these environment variables:

```env
DB_URL=jdbc:postgresql://localhost:5432/kakeibo
DB_USER=kakeibo
DB_PASSWORD=kakeibo
RABBITMQ_HOST=localhost
RABBITMQ_PORT=5672
RABBITMQ_USER=kakeibo
RABBITMQ_PASSWORD=kakeibo
RABBITMQ_VHOST=/
JWT_SECRET=change-me-dev-secret
JWT_EXP_SECONDS=3600
JWT_REFRESH_EXP_SECONDS=604800
RECEIPT_OCR_IMAGE_ADAPTER=self-host
RECEIPT_OCR_IMAGE_ADAPTER_URL=http://localhost:8000/ocr/image
```

- Be careful to use the exact key `RABBITMQ_PASSWORD`; a typo such as `RABBITMQ_PASSWOR` will cause RabbitMQ authentication to fail.
- OCR adapter modes are exactly `noop`, `lambda`, and `self-host`.
- If you do not set `RECEIPT_OCR_IMAGE_ADAPTER=self-host` or `lambda`, the backend will stay on the `noop` OCR adapter and image OCR requests will return empty text.
- The `lambda` adapter always stages image bytes in S3 before calling `/ocr/image`; set `RECEIPT_OCR_LAMBDA_S3_BUCKET` and `RECEIPT_OCR_LAMBDA_S3_REGION` in production.

## Production Release
The recommended production path is the one-shot release command.

1. Update [deploy.targets.yaml](/home/mun/dev/kakeibo-app/tools/deploy.targets.yaml) with `main` and `ocr` VM settings.
   Also set the `oci` section for registry publishing.
2. Make sure local stable env files are ready:
   - `.env.prod` for the main VM
   - `ocr-service/deploy/ocr.env` if OCR has a stable local env file to sync
3. Run:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml
```

To stream full Docker build and push logs:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml --stream-build-logs
```

What the one-shot flow does:
1. Resolve the release tag.
2. Run preflight checks:
   - validate OCI registry authentication if `oci.service_account_key_file` is configured
   - verify SSH connectivity to the OCR VM
   - verify SSH connectivity to the main VM
3. Build local images for `backend`, `frontend`, and `receipt-ocr`.
4. Push those images to OCI.
5. Bootstrap the OCR VM if `rsync`, Docker Engine, buildx, or Compose are missing.
6. Sync OCR assets, log the OCR VM into OCI if `oci.service_account_key_file` is configured, then pull and restart OCR.
7. Bootstrap the main VM if `rsync`, Docker Engine, buildx, or Compose are missing.
8. Sync main assets, log the main VM into OCI if `oci.service_account_key_file` is configured, then pull and restart the main stack.

`bootstrap-vm` is idempotent and safe to run repeatedly on Ubuntu or Debian style hosts.

The GHCR workflow publishes OCR as two variant tags on the same `receipt-ocr` image package: `<tag>-arm` for self-hosted ARM Compose and `<tag>-lambda` for AWS Lambda.

Note:
- for one-shot deploy, `main.host` in `tools/deploy.targets.yaml` is the source of truth for the staged `HOST_IP`
- if local `.env.prod` still contains an old IP, the tool rewrites the staged deploy copy to match `main.host` during main-app deploy

## Deploy Target YAML
Example:

```yaml
oci:
  registry: asia-docker.pkg.dev
  namespace: learn-java-beam
  repository_prefix: kakeibo
  target_platform: linux/amd64
  service_account_key_file: ~/.ssh/key.json

main:
  host: 1.2.3.4
  user: ubuntu
  ssh_key: ~/.ssh/kakeibo_main.pem
  remote_dir: /opt/kakeibo
  sudo: false
  env_file_name: prod.env
  secrets_env_name: .env.prod

ocr:
  host: 5.6.7.8
  user: ubuntu
  ssh_key: ~/.ssh/kakeibo_ocr.pem
  remote_dir: /opt/kakeibo-ocr
  sudo: false
  env_file_name: ocr.release.env
  secrets_env_name: ocr.env
```

Rules:
- `oci.registry` and `oci.namespace` are required if the `oci` section is present.
- `oci.repository_prefix` and `oci.target_platform` are optional.
- `oci.service_account_key_file` is optional. When set, `deploy release`, `image push`, and `image publish` run `docker login` with `_json_key`. During deploy, the tool also copies the key to each VM temporarily, logs Docker into OCI, then removes the remote key file.
- `main.host`, `main.user`, `ocr.host`, and `ocr.user` are required.
- `ssh_key` is optional. If omitted, the local SSH agent or default key is used.
- `remote_dir`, `sudo`, `env_file_name`, and `secrets_env_name` have defaults.
- `~` in `ssh_key` is expanded before use.

## Manual Fallback Flow
The lower-level commands still exist for debugging or partial reruns.

These lower-level commands still read OCI settings from environment variables unless you wrap them in your own shell exports.

Publish images only:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops image publish --tag <tag>
```

Stream full local build/push logs:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops image publish --tag <tag> --stream-build-logs
```

Bootstrap a VM manually:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm --remote-user ubuntu --remote-host <ip> --ssh-key ~/.ssh/key.pem
```

Deploy OCR only:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ocr-release --tag <tag> --remote-dir /opt/kakeibo-ocr --remote-user ubuntu --remote-host <ip>
```

Deploy main app only:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy main-release --tag <tag> --remote-dir /opt/kakeibo --remote-user ubuntu --remote-host <ip>
```

## Runtime And File Model
- `.env.prod` is the stable main-app runtime env and secret source of truth.
- `.release/prod.env` is generated per release and contains mutable image references.
- `ocr-service/deploy/ocr.env` is the stable OCR runtime env if present locally.
- `.release/ocr.release.env` is generated per release and contains the OCR image reference.
- Main app deploy syncs `docker-compose.prod.yml`, `.env.prod`, generated release env, and `env.prod.example`.
- OCR deploy syncs `docker-compose.vm.yml`, generated OCR release env, `ocr.env.example`, and optionally local `ocr.env`.

## Notes
- `tools/` replaces legacy operational scripts. New deploy or compose workflows should live here.
- `compose rebuild` exists for local maintenance, but the production path is artifact-first and does not rebuild on the VM.
- Main app deploy normalizes staged `.env.prod` so `HOST_IP` matches the selected remote host and `CORS_ALLOWED_ORIGINS` is rebuilt from that host.
- If the remote user cannot write to `/opt`, add `--sudo` to the relevant `deploy` command.
