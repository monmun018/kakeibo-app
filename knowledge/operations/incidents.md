---
title: Incidents & Postmortems
category: operations
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/dataportability/csv
last_verified: 2026-11-19
migrated_from:
  - docs/30_operations/incident-reports/README.md
  - docs/30_operations/incident-reports/paypay-csv-import-2026-11-16.md
---

# Incidents & Postmortems

> Ghi nhận các sự cố vận hành quan trọng, nguyên nhân gốc và thay đổi kiến trúc đã thực hiện để tránh tái diễn.

## 2026-11-16 — PayPay CSV Import thất bại 100%

- **Phạm vi**: Luồng Generic CSV Import cũ (`POST /import/csv/upload`, `PATCH /import/csv/sessions/{id}`, `POST /import/csv/sessions/{id}/commit`).
- **Tác động**: 8 lần upload/commit trên 2 file PayPay CSV tiếng Anh thực tế (5 dòng và 897 dòng) cho kết quả **0 giao dịch được nhập** và **100% dòng bị từ chối** đẩy vào error report.

### Đặc thù dữ liệu PayPay CSV phát hiện từ sự cố
- UTF-8 có BOM (`EF BB BF`), xuống dòng CRLF, 13 cột (bản EN: `Date & Time`, `Amount Outgoing (Yen)`, `Amount Incoming (Yen)`, `Transaction Type`, `Business Name`, `Method`, `Transaction ID`; bản JP: `取引日`, `出金金額（円）`, `入金金額（円）`, `取引内容`, `取引先`, `取引方法`, `取引番号`).
- Ô số/chữ trống dùng ký tự giữ chỗ `"-"`.
- `Transaction ID` **không duy nhất theo từng dòng** (cùng 1 ID xuất hiện ở cả dòng thanh toán, hoàn tiền và cộng điểm; mẫu 897 dòng EN có 250 ID lặp 2 lần và 1 ID lặp 4 lần). Nhiều dòng bản JP kết hợp điểm + thẻ/số dư trong cùng cột `Method`.

### 5 nguyên nhân gốc
1. **Chặn 100% ngay bước đọc ngày**: `CsvTransactionReader.parseDate()` chỉ hỗ trợ Wareki và 7 mẫu ngày không có giờ qua `LocalDate.parse(...)`, lỗi toàn bộ với định dạng `yyyy/MM/dd HH:mm:ss` (`invalid_date`).
2. **Auto-mapping cột sai lệch**: `ColumnAutoDetector.autoMapHeaders()` không hiểu cặp cột `incoming`/`outgoing` (map `Amount Outgoing (Yen)` vào 1 cột `amountColumn` duy nhất và bỏ rơi `Amount Incoming (Yen)`), đồng thời bỏ qua `Method` và `Business Name`.
3. **Lỗi ký tự giữ chỗ `"-"`: `parseAmount()` giữ lại dấu `-` trong regex `[^0-9.-]`, ném `NumberFormatException` trên 290 dòng tiền vào.**
4. **Không nhận diện loại giao dịch PayPay**: `parseType()` không nhận diện `Payment`, `Points, Balance Earned`, `Invested`, `Top-Up`, `Money Sent`, `Money Received`, `Refund`, `Points, Balance Removed`; nếu map ngây thơ 2 cột sẽ gán nhầm `Top-Up` thành `INCOME` và `Invested` thành `EXPENSE`.
5. **Thiếu ví nguồn & rơi đối tác**: người dùng có 0 ví nên lỗi `missing_account`; `recordLedgerRow()` bỏ qua `row.counterparty()` làm mất `Business Name`.

### Khắc phục đã triển khai
- Loại bỏ hoàn toàn chế độ Generic CSV map cột tự do, thay bằng kiến trúc **Preset CSV (`PAYPAY` v1 + `KAKEIBO_EXPORT` v1)** với khóa dedupe tổ hợp `paypay-csv:v1:<sha256>`, lọc `TOP_UP`/điểm và tuần tự hóa bằng `pg_advisory_xact_lock` (xem chi tiết tại [Statement Import](../features/statement-import.md)).
- Đồng thời cải thiện UX hướng dẫn tạo ví khi người dùng chưa có ví nào.

## Liên quan
- [Statement Import](../features/statement-import.md)
- [Deployment & Security](deployment-and-security.md)
