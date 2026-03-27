# Chức năng chưa hoàn thiện

Tài liệu này tổng hợp các feature còn dang dở dựa trên mã nguồn hiện tại và tài liệu trong repository.

## 1. Chưa hoàn thiện ở mức tính năng hiện tại

### 1.1 Dashboard vẫn đang ở mức beta/mock
- Frontend dashboard đang lấy dữ liệu từ mock thay vì gọi dữ liệu báo cáo thật.
- UI cũng tự hiển thị trạng thái `beta`.
- Bằng chứng:
  - `frontend/src/features/analytics/components/DashboardClient.tsx`
  - `frontend/src/features/analytics/mock.ts`
  - `backend/src/main/java/com/example/kakeibo/api/controller/ReportingController.java`

### 1.2 Receipt OCR chưa sẵn sàng production
- Luồng UI/API đã có, nhưng cấu hình mặc định vẫn dùng:
  - `image-adapter: noop`
  - `llm-provider: heuristic`
- Adapter mặc định chỉ trả warning placeholder, chưa phải OCR ảnh thật sẵn sàng dùng ngay.
- Bằng chứng:
  - `backend/src/main/resources/application.yml`
  - `backend/src/main/java/com/example/kakeibo/contexts/receipt/infrastructure/ocr/NoopImageOcrAdapter.java`
  - `frontend/src/app/tools/receipt-ocr/page.tsx`

### 1.3 Import PDF mới hoàn thiện một phần parser
- Parser hiện tại mới support rõ cho Suica.
- Pasmo/Icoca mới dừng ở placeholder để cắm rule sau.
- Bằng chứng:
  - `backend/src/main/java/com/example/kakeibo/contexts/imports/MobilePdfUtils.java`
  - `docs/architecture/14-suica-pdf-import.md`

### 1.4 Automation chưa có trong Tools
- Spec điều hướng có nhắc thêm `Automation` placeholder.
- Menu hiện tại mới có `Import PDF` và `Receipt OCR`.
- Bằng chứng:
  - `docs/architecture/15-navigation-ux-spec-v1.md`
  - `frontend/src/lib/navigation.ts`

## 2. Chưa hoàn thiện ở mức chất lượng và vận hành

### 2.1 Ledger-first chưa hoàn tất rollout
- Chưa có evidence cho việc:
  - chạy migration trên staging và lưu log kiểm chứng
  - reconcile trước/sau backfill
  - dry-run staging đầy đủ
  - rollout canary
  - metrics và alert cho invariant mismatch
  - cleanup legacy hoàn toàn
- Bằng chứng:
  - `docs/architecture/task_list.md`

### 2.2 Test coverage còn thiếu ở các luồng quan trọng
- Vẫn còn thiếu:
  - integration test cho create/update/reversal/transfer
  - integration test cho import/OCR sign mapping
  - integration test cho idempotency
  - concurrency test
  - data migration test
- Bằng chứng:
  - `docs/architecture/task_list.md`

### 2.3 Snapshot/balance invariant chưa được đóng vòng kiểm soát
- Checklist go-live vẫn còn các mục chưa hoàn tất:
  - không còn write-path bypass ledger
  - snapshot luôn khớp với tổng transaction
  - có cảnh báo chủ động khi invariant mismatch > 0
- Bằng chứng:
  - `docs/architecture/task_list.md`

## 3. Feature ở roadmap nhưng chưa thấy hiện thực đầy đủ trong app

### 3.1 Core features giai đoạn tiếp theo
- Recurring transactions
- Import enhancements: CSV quality, dedupe UX, category mapping
- Improved dashboards
- Bằng chứng:
  - `docs/architecture/12-evolution-roadmap.md`

### 3.2 Advanced features
- Household sharing with roles
- Savings goals
- Mobile app integration
- Advanced OCR enhancements
- Bằng chứng:
  - `docs/architecture/12-evolution-roadmap.md`

## 4. Ghi chú

- `docs/danh-sach-chuc-nang.md` có ghi Receipt OCR đang chờ triển khai code, nhưng code hiện tại thực tế đã có một phần flow UI/API. Vì vậy nên xem tài liệu này là snapshot cũ, còn trạng thái chính xác hơn phải đối chiếu với code hiện tại.
