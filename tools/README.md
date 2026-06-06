# Kakeibo Ops

`tools/` contains the repository-local VM operations tool, packaged as `kakeibo_ops`.

The deploy business surface is intentionally small:
- update a VM by pulling already-built GHCR images and restarting Docker Compose
- bootstrap a new Ubuntu/Debian VM with Docker Engine and Compose

GitHub Actions owns image build/publish. The VM tool does not build images.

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
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy --help
```

## Command Surface
Only the `deploy` group is registered:

```text
deploy ui
deploy update-vm
deploy bootstrap-vm
```

Removed command groups/use cases:
- `env`
- `compose`
- `health`
- `ocr`
- `service`
- `deploy sync-src`
- `deploy sync-assets`
- `deploy pull-up`
- `deploy ocr-sync-assets`
- `deploy ocr-pull-up`

## Web UI
Start the local Deploy UI:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ui
```

Open `http://127.0.0.1:8765`.

The UI supports:
- `Update VM` with scope `ALL`
- `Update VM` with scope `OCR only`
- SSH key attachment
- release/secrets env file attachment
- dry-run first, then live deploy
- local encrypted GitHub token config at `/config`

The Config page stores the GitHub access token in `~/.kakeibo_ops/config.sqlite3`. The value is encrypted with a local Fernet key at `~/.kakeibo_ops/config.key` using `0600` permissions.

## Manual CLI
Bootstrap a VM manually:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm --remote-user ubuntu --remote-host <ip> --ssh-key ~/.ssh/key.pem
```

Update the main VM:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy update-vm --scope all --remote-dir /opt/kakeibo --remote-user ubuntu --remote-host <ip>
```

Update only OCR:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy update-vm --scope ocr-only --remote-dir /opt/kakeibo-ocr --remote-user ubuntu --remote-host <ip>
```

Add `--dry-run` to preview commands and `--sudo` when the remote user needs sudo to prepare `/opt/...`.

## Runtime File Model
- Main VM default dir: `/opt/kakeibo`
- Main release env: `prod.env`
- Main secrets env: `.env.prod`
- Main compose file on VM: `docker-compose.prod.yml`
- OCR VM default dir: `/opt/kakeibo-ocr`
- OCR release env: `ocr.release.env`
- OCR secrets env: `ocr.env`
- OCR compose file on VM: `docker-compose.vm.yml`

## Notes
- `tools/cleanup-build.sh` remains a separate local maintenance script for deleting local build/cache artifacts.
- If the remote user cannot write to `/opt`, use `--sudo`.
