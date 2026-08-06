# Tổng Quan Hệ Thống

## Mục đích
- Cung cấp kiến trúc kỹ thuật cấp cao canonical của dự án.

## Phạm vi
- Hình thái runtime
- Các quyết định kiến trúc cốt lõi
- Thành phần chính và mô hình giao tiếp
- Security, deployment, và observability ở mức tóm tắt

## Mô hình runtime hiện tại
- Frontend: ứng dụng Next.js App Router
- Backend: Spring Boot monolith
- Database: PostgreSQL với Flyway
- Observability: Actuator, endpoint Prometheus, structured logs

## Các quyết định kiến trúc chính
- Triển khai theo hướng monolith-first để giảm độ phức tạp vận hành.
- Ưu tiên một cơ sở dữ liệu PostgreSQL duy nhất.
- Tách biệt rõ ràng theo bounded context bên trong monolith.
- Xác thực dựa trên JWT ở backend.
- Sẵn sàng cho cloud nhưng tránh phức tạp nền tảng quá sớm.

## Topology cấp cao

```mermaid
flowchart LR
  FE["Next.js frontend"]
  API["Spring Boot backend"]
  DB[("PostgreSQL")]
  OBS["Actuator / Prometheus / JSON logs"]

  FE -->|REST/JSON| API
  API --> DB
  API --> OBS
```

## Các thành phần chính
- `api`
  - HTTP adapters, DTOs, validation, exception handling
- `contexts`
  - Bounded contexts cho hành vi nghiệp vụ
- `platform`
  - Security, configuration, observability
- `sharedkernel`
  - Shared domain primitives

## Mô hình giao tiếp
- Luồng chính hiện tại là REST đồng bộ giữa frontend và backend.
- Các mô hình bất đồng bộ vẫn chủ yếu ở mức tương lai hoặc được nội bộ hóa trong monolith.

## Tóm tắt security
- Xác thực và phân quyền JWT trong luồng security của backend
- Validation, truy cập dữ liệu theo người dùng, và secrets qua biến môi trường

## Tóm tắt observability
- Structured logs ra stdout
- Các endpoint health/info/prometheus
- Metrics và alerts đã có về mặt ý tưởng, nhưng vẫn cần hardening thêm

## Tài liệu liên quan
- [current-backend-architecture.md](current-backend-architecture.md)
- [deployment-observability-and-security.md](../../30_operations/deployment-observability-and-security.md)
