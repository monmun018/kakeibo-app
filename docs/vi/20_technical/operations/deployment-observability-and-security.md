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
  1. Jenkins build và publish container image
  2. Release env trên VM trỏ tới image ref cần chạy
  3. Jenkins deploy các image đã chọn bằng các runtime manifest Compose được commit trong repository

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
- Jenkins là orchestrator duy nhất được hỗ trợ cho build và deployment.
- `docker-compose.yml`, `docker-compose.prod.yml`, và Compose file của OCR VM vẫn là các runtime manifest được commit để quy trình deployment sử dụng.
- Runtime configuration và secret do môi trường deployment được Jenkins quản lý cung cấp; các giá trị này không được commit vào repository.

## Luồng release
Luồng release được hỗ trợ là Jenkins publish artifact và thực hiện deployment:

1. Jenkins chạy các stage build và test bắt buộc, sau đó publish các container image đã chọn.
2. Jenkins cung cấp release environment, gồm image reference và runtime secret.
3. Jenkins deploy stack ứng dụng chính và OCR từ các Compose manifest được commit trong repository.
4. Pipeline chạy các smoke check bắt buộc trước khi xem promotion là hoàn tất.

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
- Jenkins là nguồn publish image và sở hữu việc deployment các image đó.
- On the main app VM, `.env.prod` also stores the fixed OCR endpoint `http://10.148.0.4:8000/ocr/image`.
- Khi bật Google Sign-In, `.env.prod` cũng nên mang cùng giá trị cho `GOOGLE_CLIENT_ID` và `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.

## Tài liệu liên quan
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
