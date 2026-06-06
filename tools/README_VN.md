# Kakeibo Ops

`tools/` chứa tool vận hành VM cục bộ của repository, đóng gói dưới tên `kakeibo_ops`.

Bề mặt nghiệp vụ deploy hiện được thu gọn còn:
- update VM bằng cách pull image đã build sẵn từ GHCR và restart Docker Compose
- bootstrap VM Ubuntu/Debian mới với Docker Engine và Compose

GitHub Actions chịu trách nhiệm build/publish image. Tool trên VM không build image nữa.

## Điểm Vào
- command sau khi cài: `kakeiboctl`
- chạy theo module: `PYTHONPATH=tools/src python3 -m kakeibo_ops`

Cài editable:

```bash
python3 -m pip install -e tools
```

Kiểm tra:

```bash
kakeiboctl --help
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy --help
```

## Bề Mặt Command
Chỉ còn register group `deploy`:

```text
deploy ui
deploy update-vm
deploy bootstrap-vm
```

Các command/use case đã bỏ:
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
Chạy Deploy UI local:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ui
```

Mở `http://127.0.0.1:8765`.

UI hỗ trợ:
- `Update VM` scope `ALL`
- `Update VM` scope `OCR only`
- đính kèm SSH key
- đính kèm release/secrets env file
- dry-run trước, deploy thật sau
- trang `/config` lưu GitHub token local có mã hóa

Trang Config lưu GitHub access token vào `~/.kakeibo_ops/config.sqlite3`. Token được mã hóa bằng Fernet key ở `~/.kakeibo_ops/config.key` với quyền `0600`.

## CLI Thủ Công
Bootstrap VM:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm --remote-user ubuntu --remote-host <ip> --ssh-key ~/.ssh/key.pem
```

Update main VM:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy update-vm --scope all --remote-dir /opt/kakeibo --remote-user ubuntu --remote-host <ip>
```

Update riêng OCR:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy update-vm --scope ocr-only --remote-dir /opt/kakeibo-ocr --remote-user ubuntu --remote-host <ip>
```

Thêm `--dry-run` để xem command trước và `--sudo` khi SSH user cần sudo để chuẩn bị `/opt/...`.

## Runtime File Model
- Main VM default dir: `/opt/kakeibo`
- Main release env: `prod.env`
- Main secrets env: `.env.prod`
- Main compose file trên VM: `docker-compose.prod.yml`
- OCR VM default dir: `/opt/kakeibo-ocr`
- OCR release env: `ocr.release.env`
- OCR secrets env: `ocr.env`
- OCR compose file trên VM: `docker-compose.vm.yml`

## Ghi Chú
- `tools/cleanup-build.sh` vẫn giữ như script maintenance cục bộ để xóa build/cache artifacts.
- Nếu remote user không có quyền ghi vào `/opt`, dùng `--sudo`.
