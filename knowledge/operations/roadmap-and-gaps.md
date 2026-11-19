---
title: Roadmap, Known Limitations & Technical Debt
category: operations
status: canonical
verified_against:
  - backend/src/main/java/kakeibo
  - frontend/src/features
  - ocr-service/app
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/business-rules/product-gaps-and-known-limitations.md
  - docs/10_product/roadmap/roadmap-and-future-scope.md
  - docs/20_engineering/backend/receipt-and-imports-technical-debt.md
  - docs/10_product/domain/capability-map.md
---

# Roadmap, Known Limitations & Technical Debt

> Tổng hợp trung thực các giới hạn hiện tại của sản phẩm, nợ kỹ thuật đã xác nhận trong mã nguồn và phạm vi định hướng cho các giai đoạn tiếp theo.

## 1. Giới hạn sản phẩm hiện tại (Known Limitations)

| Khu vực | Giới hạn hiện hành |
| --- | --- |
| **Ledger & Transactions** | Chưa có Split Transactions (chia giao dịch nhiều danh mục), Recurring Transactions (giao dịch định kỳ), hay chuyển khoản xuyên tiền tệ. |
| **Reporting & FX** | Tỷ giá FX dùng bảng tĩnh trong `application.yml` (`kakeibo.fx.rates`), chưa cập nhật tỷ giá thị trường tự động. |
| **PDF Statement Import** | Chỉ có profile `SUICA` sẵn sàng; `PASMO` và `ICOCA` mới ở mức stub. Không hỗ trợ PDF scan ảnh. |
| **Bank Direct Import** | Chỉ hỗ trợ `MUFG` (`provider_code = 101`) và yêu cầu MongoDB. |
| **Mail Import** | Chỉ hỗ trợ **Mercari / Merpay**, chiều `EXPENSE` `JPY`, chạy thủ công (không polling tự động). Chưa có UX Phase 2–3 (tổng hợp theo run, tìm kiếm server-side, auto-confirm). |
| **Receipt OCR** | Profile `jp-receipt-v1` chỉ hỗ trợ **1 trang ảnh hóa đơn tiếng Nhật** (`image/jpeg`, `image/png`), không gọi cloud VLM fallback; chưa đảm bảo thuế chi tiết/địa chỉ/line items. Dev mặc định adapter `noop`. |
| **Notifications & Realtime** | Chỉ mới có 2 frontend SSE adapters (`notifications`, `receipts`); chưa có Push/Email/SMS và notification preferences. |
| **Dashboard** | Chưa có khối hóa đơn sắp đến hạn (upcoming bills), phát hiện giao dịch bất thường/trùng lặp, mục tiêu tiết kiệm (savings goals) và biểu đồ lịch sử Net Worth. |

## 2. Nợ kỹ thuật kiến trúc cần xử lý (Technical Debt)

1. **Ranh giới Context ở Backend**:
   - MUFG import còn phụ thuộc trực tiếp vào một số domain repository/command service của `ledger`.
   - Backup/Restore còn dùng trực tiếp một số JPA repository của `ledger`.
   - Vòng gọi hai chiều giữa `identity` và `ledger` (default category provisioning và tra cứu `baseCurrency`).
2. **Đồng bộ hợp đồng Receipt Capabilities**:
   - `ReceiptController.getCapabilities()` đang khai báo `maxPagesPerReceipt=10` và chấp nhận `webp`/`heic`/`pdf`, trong khi `ocr-service` `jp-receipt-v1` thực thi `maxPages=1` và chỉ liệt kê `image/jpeg`, `image/png`.
3. **Dọn dẹp Legacy Endpoints**:
   - Các alias legacy `/receipts/events`, `/api/bff/receipt-events`, `/receipts/uploads/register`, `/drafts/{id}` vẫn còn tồn tại chờ đợt dọn dẹp sau khi xác nhận không còn client cũ.
4. **Chuẩn hóa i18n Frontend**:
   - Một số chuỗi tiếng Việt vẫn còn hardcode trong `ExportScreen.tsx`, `BackupScreen.tsx` và `receiptsRealtimeAdapter.ts` (cần chuyển sang `useI18n()` đủ 3 ngôn ngữ `en`/`ja`/`vi`).
5. **Rate Limiting phân tán**:
   - Auth/Reauth rate limiter hiện chạy in-memory theo từng backend instance; nếu scale nhiều replica backend cần chuyển sang cơ chế dùng chung (ví dụ Redis hoặc DB).

## 3. Phạm vi tương lai (Future Scope)

- **Gia đình & Cộng tác**: chia sẻ hộ gia đình (household sharing) và phân quyền chi tiết.
- **Tự động hóa tài chính**: giao dịch lặp lại (recurring transactions), nhắc hóa đơn đến hạn, mục tiêu tiết kiệm (savings goals) và mục `Tools → Automation`.
- **Mở rộng Import & OCR**: hoàn thiện `PASMO`/`ICOCA`, mở rộng nhà cung cấp Mail Import ngoài Mercari, nâng cao độ chính xác JP KIE và hỗ trợ đa ngôn ngữ hóa đơn.
- **Nền tảng & Kênh thông báo**: ứng dụng di động native, Push/Email notifications, và cảnh báo vận hành (Alertmanager / distributed tracing).

## Liên quan
- [Kiến trúc Backend](../architecture/backend-architecture.md)
- [Receipt OCR](../features/receipt-ocr.md)
- [Statement Import](../features/statement-import.md)
- [Mail Import](../features/mail-import.md)
