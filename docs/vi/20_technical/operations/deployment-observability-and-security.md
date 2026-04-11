# Triển Khai, Observability, Và Security

## Mục đích
- Tổng hợp các hướng dẫn vận hành và nền tảng từ bộ tài liệu kiến trúc cũ.

## Phạm vi
- Mô hình triển khai
- Tóm tắt CI/CD
- Tư thế security
- Tóm tắt observability
- Hướng dẫn tooling production

## Mô hình triển khai
- Frontend và backend là hai deployable tách biệt
- Backend Spring Boot dưới dạng artifact/container
- Frontend Next.js dưới dạng artifact
- PostgreSQL là data store chính
- Runtime PoC hiện tại được tách thành:
  - một VM ứng dụng chính chạy `frontend`, `backend`, `db`, và `rabbitmq` bằng Docker Compose
  - một VM OCR chỉ chạy `receipt-ocr`
- Lời gọi OCR dùng endpoint nội bộ cố định `http://10.148.0.4:8000/ocr/image`
- Flow deploy production theo hướng artifact-first:
  1. Build image cục bộ
  2. Push image lên OCI-compatible registry
  3. Tạo release env file với image ref bất biến
  4. Chỉ đồng bộ deploy assets lên VM đích
  5. Pull và start trên VM mà không rebuild từ source

## Tóm tắt CI/CD
- Build và test backend/frontend
- Build deployable artifacts
- Deploy lên staging
- Chạy smoke hoặc E2E checks
- Promote lên production với rollout có kiểm soát

## Tóm tắt security
- Auth dựa trên JWT
- Có thể bật Google Sign-In bằng cách cấu hình đồng thời `GOOGLE_CLIENT_ID` cho backend verify token và `NEXT_PUBLIC_GOOGLE_CLIENT_ID` cho nút ở frontend.
- OAuth web app của Google phải khai báo frontend origin trong Authorized JavaScript Origins; popup sign-in vẫn được đổi sang cặp JWT nội bộ của ứng dụng trước khi gọi API bảo vệ.
- Validation input và authorization ở backend
- Quản lý secret qua biến môi trường ở local, và secret storage được quản lý ở môi trường cloud
- TLS và hardening hạ tầng được quản lý ở môi trường triển khai

## Tóm tắt observability
- Structured JSON logs
- Các endpoint health/info/prometheus
- Metrics cho request, error, latency, và business signals
- Alerts và tracing sâu hơn vẫn là khu vực cần hardening thêm

## Tooling production
- Tooling vận hành canonical hiện nằm dưới `tools/`.
- Các bề mặt CLI chính:
  - `python3 -m kakeibo_ops env init`
  - `python3 -m kakeibo_ops compose up|down|restart|rebuild|status|logs`
  - `python3 -m kakeibo_ops image build|push|publish`
  - `python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml`
  - `python3 -m kakeibo_ops deploy bootstrap-vm`
  - `python3 -m kakeibo_ops release write-env`
  - `python3 -m kakeibo_ops deploy ocr-release`
  - `python3 -m kakeibo_ops deploy ocr-sync-assets`
  - `python3 -m kakeibo_ops deploy ocr-pull-up`
  - `python3 -m kakeibo_ops deploy main-release`
  - `python3 -m kakeibo_ops deploy sync-assets`
  - `python3 -m kakeibo_ops deploy pull-up`
  - `python3 -m kakeibo_ops deploy sync-src`
  - `python3 -m kakeibo_ops service install-systemd`
  - `python3 -m kakeibo_ops health check`
  - `python3 -m kakeibo_ops ocr ping`
- `scripts/` has been removed. `tools/` is the only supported operational entrypoint.
- `compose rebuild` remains available for local or maintenance scenarios, but it is not the recommended production path.

## Luồng release
Hướng đi khuyến nghị hiện là release một lần bằng YAML:

1. Update `tools/deploy.targets.yaml` with `oci`, `main`, and `ocr` settings.
2. Run:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml
```

Luồng release một lần:
1. Resolve the release tag.
2. Publish images.
3. Bootstrap the OCR VM if needed.
4. Deploy OCR.
5. Bootstrap the main VM if needed.
6. Deploy the main app stack.

Fallback thủ công vẫn khả dụng:

1. Bootstrap each VM once:

```bash
export REMOTE_USER=gcp-vm
export SSH_KEY=~/.ssh/dev_env

export REMOTE_HOST=<vm-public-ip>
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm
```

2. Choose a release tag:

```bash
export TAG=$(git rev-parse --short HEAD)
```

3. Run `python3 -m kakeibo_ops image publish --tag <tag>`.
4. Run `python3 -m kakeibo_ops deploy ocr-release --tag <tag>`.
5. Run `python3 -m kakeibo_ops deploy main-release --tag <tag> --remote-dir /opt/kakeibo`.

## Hạ tầng PoC
- Main app VM:
  - recommended machine type: `e2-standard-4`
  - 4 vCPU / 16 GB RAM
  - 80-100 GB SSD
- OCR VM:
  - recommended machine type: `n4-standard-4`
  - 4 vCPU / 16 GB RAM
  - 50-100 GB SSD
- Main app compose source: [docker-compose.prod.yml](../../../docker-compose.prod.yml)
- OCR VM compose source: [docker-compose.vm.yml](../../../ocr-service/deploy/docker-compose.vm.yml)
- OCR VM env template: [ocr.env.example](../../../ocr-service/deploy/ocr.env.example)

## Phân tách môi trường
- `.env.prod` stores stable runtime settings and secrets.
- The generated release env stores mutable image refs such as `BACKEND_IMAGE`, `FRONTEND_IMAGE`, and `RECEIPT_OCR_IMAGE`.
- The local repository `.env.prod` is the source of truth for stable main app runtime config; `deploy main-release` syncs it to the VM on each release.
- During main app deploy, the staged `.env.prod` is normalized so `HOST_IP` matches `REMOTE_HOST`, and `CORS_ALLOWED_ORIGINS` is rebuilt from that `HOST_IP`.
- On the main app VM, `.env.prod` also stores the fixed OCR endpoint `http://10.148.0.4:8000/ocr/image`.
- Khi bật Google Sign-In, `.env.prod` cũng nên mang cùng giá trị cho `GOOGLE_CLIENT_ID` và `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.
- If local `ocr-service/deploy/ocr.env` exists, `deploy ocr-release` syncs it to the OCR VM as the stable OCR runtime config.
- `deploy ocr-release` uses `.release/ocr.release.env` for OCR image tags, creates `/opt/kakeibo-ocr` if missing, and bootstraps `ocr.env` from `ocr.env.example` only as a fallback if no local `ocr.env` is synced and the VM has not been initialized yet.

## Cần xác nhận
- Dự án có muốn một CI job tương lai để tự động hóa `image publish` và `release write-env` hay không.
- Quy ước OCI registry path nào sẽ trở thành chuẩn của team.

## Tài liệu liên quan
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
