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
- PostgreSQL là business data store chính và Redis 7 là web-session store của Next.js
- Runtime PoC hiện tại được tách thành:
  - một VM ứng dụng chính chạy `frontend`, `backend`, `db`, `rabbitmq`, và `redis` bằng Docker Compose
  - một VM OCR chỉ chạy `receipt-ocr`
- Lời gọi OCR dùng endpoint nội bộ cố định `http://10.148.0.4:8000/ocr/image`
- Flow deploy production theo hướng artifact-first:
  1. GitHub Actions build và publish container image lên GHCR/GitHub Packages
  2. Release env trên VM trỏ tới image ref cần chạy
  3. Deploy tool pull và restart VM stack mà không rebuild từ source

## Tóm tắt CI/CD
- Build và test backend/frontend
- Build deployable artifacts
- Deploy lên staging
- Chạy smoke hoặc E2E checks
- Promote lên production với rollout có kiểm soát

## Tóm tắt security
- Spring vẫn sở hữu JWT phía sau Next.js BFF; browser chỉ nhận opaque cookie `__Host-kakeibo_session`
- Redis key chỉ chứa SHA-256 của opaque session ID và hết hạn không muộn hơn refresh token.
- Production bắt buộc có `BFF_SHARED_SECRET`, `APP_ORIGIN`, `REDIS_URL` và `SESSION_STORE_DRIVER=redis`; BFF secret không được đặt dưới tên `NEXT_PUBLIC_*` hoặc Docker build argument.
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
  - `python3 -m kakeibo_ops deploy bootstrap-vm`
  - `python3 -m kakeibo_ops deploy update-vm --scope all`
  - `python3 -m kakeibo_ops deploy update-vm --scope ocr-only`
  - `python3 -m kakeibo_ops deploy ui`
- `scripts/` has been removed. `tools/` is the only supported operational entrypoint.
- Build/publish image do GitHub Actions xử lý, không nằm trong deploy tool trên VM.

## Luồng release
Hướng đi khuyến nghị hiện là GitHub Actions publish image, sau đó VM pull/restart:

1. GitHub Actions publish container image lên GHCR/GitHub Packages.
2. Xác nhận release env trên VM đang trỏ tới tag image cần chạy.
3. Khởi động Deploy UI local:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ui
```

Luồng Deploy UI:
1. Chọn scope Update VM: `ALL` hoặc `OCR only`.
2. Chạy dry-run trước.
3. Chạy operation đã chọn trên VM target.

Fallback thủ công vẫn khả dụng:

1. Bootstrap each VM once:

```bash
export REMOTE_USER=gcp-vm
export SSH_KEY=~/.ssh/dev_env

export REMOTE_HOST=<vm-public-ip>
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm
```

2. Update main VM bằng `python3 -m kakeibo_ops deploy update-vm --scope all --remote-dir /opt/kakeibo`.
3. Update riêng OCR bằng `python3 -m kakeibo_ops deploy update-vm --scope ocr-only --remote-dir /opt/kakeibo-ocr`.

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
- Release env trên VM stores mutable image refs such as `BACKEND_IMAGE`, `FRONTEND_IMAGE`, and `RECEIPT_OCR_IMAGE`.
- GitHub Actions là nguồn publish image; deploy trên VM pull image từ GHCR.
- On the main app VM, `.env.prod` also stores the fixed OCR endpoint `http://10.148.0.4:8000/ocr/image`.
- Khi bật Google Sign-In, `.env.prod` cũng nên mang cùng giá trị cho `GOOGLE_CLIENT_ID` và `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- `.env.prod` phải cung cấp `BFF_SHARED_SECRET` mạnh cho cả frontend và backend cùng public `APP_ORIGIN`; Redis mặc định dùng địa chỉ Compose private `redis://redis:6379`.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.

## Cần xác nhận
- Có nên quản lý update release env trên VM bằng một GitHub Actions workflow riêng, hay tiếp tục thủ công.

## Tài liệu liên quan
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
