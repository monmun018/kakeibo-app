---
title: Budgets, Calendar & Reporting
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/ledger/budget
  - backend/src/main/java/kakeibo/contexts/reporting
  - backend/src/main/java/kakeibo/api/controller/BudgetController.java
  - backend/src/main/java/kakeibo/api/controller/ReportingController.java
  - frontend/src/features/budgets
  - frontend/src/features/calendar
  - frontend/src/features/analytics
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/workflows/calendar.md
  - docs/20_engineering/frontend/dashboard-actionable-overview-spec.md
---

# Budgets, Calendar & Reporting

> Cung cấp lớp theo dõi ngân sách tháng theo danh mục, lịch giao dịch đa góc nhìn (Month/Week/Day), Dashboard điều hành trực tiếp từ API và hệ thống Reporting đa tiền tệ dựa trên snapshot.

## Tóm tắt & Phạm vi

- **Trạng thái**: `canonical`.
- **Chính xác hóa so với tài liệu cũ**:
  - **Dashboard** (`DashboardClient.tsx`) đã chạy **100% live API**, không còn là bản mock/beta như mô tả cũ.
  - **Calendar** đã vượt giai đoạn Phase 1: hỗ trợ đầy đủ 3 chế độ **Month / Week / Day**, kéo-thả đổi ngày (`dragOverDate`), bộ lọc và thao tác thêm/sửa/xóa ngay trong panel ngày.

## Nghiệp vụ & Quy tắc cốt lõi

### 1. Budgets (Ngân sách tháng)
- Thiết lập hạn mức theo từng **expense category** cho mỗi tháng (`month` luôn chuẩn hóa về ngày 1 của tháng).
- Đặt `amount <= 0` qua `POST /budgets` sẽ xóa ngân sách của danh mục đó trong tháng.
- **Cảnh báo ngưỡng tự động**: khi có biến động chi tiêu, `BudgetImpactChangedConsumer` (qua Transactional Outbox + RabbitMQ) chạy `BudgetThresholdEvaluator`; khi vượt mốc **80%** hoặc **100%** sẽ phát sự kiện `BudgetThresholdReachedV1` để `notifications` tạo thông báo in-app.
- **Loại trừ**: các giao dịch `TRANSFER`, `ADJUSTMENT` và `account_deletion_transfer` không tính vào chi tiêu ngân sách.

### 2. Reporting & Monthly Snapshots
- **Snapshot-first + Đồng bộ trong transaction ghi**:
  - Bảng `monthly_currency_snapshots` và `monthly_category_snapshots` lưu tổng hợp tháng.
  - `MonthlySnapshotRebuildConsumer` chạy với `Propagation.MANDATORY` ngay trong `beforeCommit` của mọi transaction làm thay đổi giao dịch, danh mục hoặc backup restore → đảm bảo **read-your-writes**, nếu rebuild lỗi thì rollback cả mutation.
- **Quy đổi đa tiền tệ (`FxConversionService`)**:
  - Quy đổi về `baseCurrency` của người dùng (làm tròn 6 chữ số thập phân `HALF_UP`) cho Net Worth, Monthly Summary và Cashflow Range.
  - Tỷ giá hiện tại cấu hình tĩnh trong `application.yml` (`kakeibo.fx.rates`: `VND=1`, `USD=25000`, `JPY=165`, `EUR=27000`).

### 3. Dashboard & Calendar
- **Dashboard (`/dashboard`, `DashboardClient.tsx`)**:
  - KPI tài chính (Net Worth, Thu tháng, Chi tháng, Ròng tháng).
  - Biểu đồ xu hướng chi tiêu tích lũy (`Recharts AreaChart` từ `/reports/cashflow-range`).
  - Top 5 danh mục chi tiêu (`CategoryRanking`), cảnh báo rủi ro ngân sách (`over` >100% / `warning` ≥80% / `healthy`), mục cần chú ý (ngân sách vượt ngưỡng + giao dịch chưa phân loại) và danh sách giao dịch gần đây có thể sửa trực tiếp.
- **Calendar (`/calendar`, `CalendarScreen.tsx`)**:
  - 3 chế độ `month` / `week` / `day`, layout riêng cho desktop và mobile.
  - Lọc theo `accountId`, `categoryId`, `type`; xem chi tiết ngày (`DayDetailPanel`), thêm/sửa/xóa và kéo-thả chuyển ngày giao dịch.

## Luồng cập nhật Reporting & Cảnh báo ngân sách

```mermaid
flowchart LR
    TX["Ghi/Sửa/Xóa Transaction\n(PostgreSQL TX)"]
    SNAP["MonthlySnapshotRebuildConsumer\n(beforeCommit, MANDATORY)"]
    OUTBOX["Transactional Outbox\n(same PG TX)"]
    RMQ[["RabbitMQ\nkakeibo.budget.transaction-events"]]
    EVAL["BudgetThresholdEvaluator\n(80% / 100%)"]
    NOTIF["Notification Inbox\n+ SSE notification.changed"]

    TX --> SNAP
    TX --> OUTBOX
    OUTBOX --> RMQ
    RMQ --> EVAL
    EVAL --> NOTIF
```

## Kiến trúc & Điểm chạm mã nguồn

- **Backend Endpoints**:
  - `BudgetController` (`/budgets`): `POST /budgets`, `GET /budgets?month=yyyy-MM-dd`.
  - `ReportingController` (`/reports`):
    - `GET /reports/monthly-summary?month=yyyy-MM`
    - `GET /reports/calendar-month?month=yyyy-MM&accountId=&categoryId=&type=`
    - `GET /reports/calendar-day?date=yyyy-MM-dd&accountId=&categoryId=&type=`
    - `GET /reports/net-worth`
    - `GET /reports/cashflow-range?from=yyyy-MM-dd&to=yyyy-MM-dd`
- **Backend Contexts**: `backend/src/main/java/kakeibo/contexts/ledger/budget/`, `backend/src/main/java/kakeibo/contexts/reporting/`.
- **Frontend**:
  - `frontend/src/features/budgets/` (`/budgets` — hỗ trợ tạo/sửa/xóa luôn danh mục ngay trên màn hình)
  - `frontend/src/features/calendar/` (`/calendar`)
  - `frontend/src/features/analytics/` (`/dashboard`)

## Giới hạn đã biết

- Tỷ giá FX đang là bảng tĩnh trong `application.yml`, chưa tự động đồng bộ tỷ giá thị trường.
- Các hạng mục Dashboard v2 chưa triển khai: khối hóa đơn định kỳ sắp đến hạn (chưa có domain recurring), phát hiện giao dịch bất thường/trùng lặp, mục tiêu tiết kiệm (savings goals) và biểu đồ lịch sử Net Worth theo thời gian.

## Liên quan
- [Ledger & Transactions](ledger-and-transactions.md)
- [Notifications & Realtime](notifications-and-realtime.md)
- [Roadmap & Gaps](../operations/roadmap-and-gaps.md)
