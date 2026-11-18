# Báo Cáo Phân Tích Sự Cố Import CSV PayPay

**Ngày báo cáo:** 2026-11-16  
**Phạm vi:** Luồng Import CSV tổng quát (`POST /import/csv/upload`, `PATCH /import/csv/sessions/{id}`, `POST /import/csv/sessions/{id}/commit`)  
**Trạng thái:** Đã xác định lỗi chặn trực tiếp và các lỗi tiếp theo trên hai file PayPay tiếng Anh

---

## 1. Tóm tắt sự cố

Người dùng tải lên hai file CSV xuất trực tiếp từ PayPay trên môi trường production (`kakeibo-backend` / `kakeibo-db`), nhưng toàn bộ các lần thử commit đều trả về **0 giao dịch được import** và **100% số dòng bị đẩy vào error report**:

| Lần thử | Tên file | Tổng dòng | Hợp lệ | Lỗi | Trạng thái | Chiến lược unmatched |
| --- | --- | ---: | ---: | ---: | --- | --- |
| 1 | `Transactions_20250101-20251231.csv` | 5 | 0 | 5 | `COMMITTED` | `STRICT` |
| 2 | `Transactions_20250101-20251231.csv` | 5 | 0 | 5 | `COMMITTED` | `STRICT` |
| 3 | `Transactions_20260401-20261116.csv` | 897 | 0 | 897 | `COMMITTED` | `STRICT` |
| 4 | `Transactions_20260401-20261116.csv` | 897 | 0 | 897 | `COMMITTED` | `AUTO_CREATE` |
| 5 | `Transactions_20260401-20261116.csv` | 897 | 0 | 897 | `COMMITTED` | `STRICT` |
| 6 | `Transactions_20260401-20261116.csv` | 897 | - | - | `PREVIEWING` | `STRICT` |
| 7 | `Transactions_20260401-20261116.csv` | 897 | 0 | 897 | `COMMITTED` | `STRICT` |
| 8 | `Transactions_20260401-20261116.csv` | 897 | - | - | `PREVIEWING` | `STRICT` |

File gốc và file error report được lưu cục bộ (gitignored) trong worktree tại:
- `.local-fixtures/paypay/Transactions_20260401-20261116.csv`
- `.local-fixtures/paypay/Transactions_20260401-20261116_error_report.csv`
- `.local-fixtures/paypay/Transactions_20250101-20251231.csv`
- `.local-fixtures/paypay/Transactions_20250101-20251231_error_report.csv`

---

## 2. Cấu trúc các mẫu CSV PayPay

### 2.1. Thông số kỹ thuật file
- **Encoding:** UTF-8 có BOM (`EF BB BF`)
- **Line ending:** CRLF (`\r\n`)
- **Delimiter:** dấu phẩy `,` (có dùng dấu ngoặc kép `"` cho số tiền có dấu phẩy hàng nghìn như `"5,283"` và giá trị có dấu phẩy như `"Points, Balance Earned"`)
- **13 cột header quan sát được:**
  1. `Date & Time`
  2. `Amount Outgoing (Yen)`
  3. `Amount Incoming (Yen)`
  4. `Amount Outgoing Overseas`
  5. `Currency`
  6. `Exchange Rate (Yen)`
  7. `Country Paid In`
  8. `Transaction Type`
  9. `Business Name`
  10. `Method`
  11. `Payment Option`
  12. `User`
  13. `Transaction ID`

### 2.2. Thống kê nội dung trên mẫu 897 dòng (`2026-04-02` đến `2026-11-16`)
- **Định dạng `Date & Time`:** 100% dòng (897/897 và 5/5) có độ dài 19 ký tự dạng `yyyy/MM/dd HH:mm:ss` (ví dụ `2026/11/16 12:37:03`).
- **Placeholder ô trống:** dùng dấu gạch ngang `"-"` (không dùng chuỗi rỗng hay `"0"`).
- **Số tiền trong nước:** mọi dòng đều có đúng 1 trong 2 cột `Amount Outgoing (Yen)` hoặc `Amount Incoming (Yen)` chứa số nguyên dương (có thể có dấu phẩy `,`), cột còn lại là `"-"`. Không có dòng nào thiếu cả hai hoặc có cả hai.
- **Giao dịch nước ngoài (`Amount Outgoing Overseas != "-"`):** 5/897 dòng (`Currency = JPY`, `Country Paid In = US`), `Amount Outgoing (Yen)` vẫn có giá trị Yên đã quy đổi.
- **Phân bố `Transaction Type` (897 dòng):**

| `Transaction Type` | Số dòng | Cột tiền có giá trị | Bản chất nghiệp vụ |
| --- | ---: | --- | --- |
| `Payment` | 377 | `Amount Outgoing (Yen)` | Chi tiêu thanh toán tại cửa hàng/dịch vụ |
| `Points, Balance Earned` | 267 | `Amount Incoming (Yen)` | Điểm thưởng / hoàn điểm tích lũy (`PayPay Point`) |
| `Invested` | 212 | `Amount Outgoing (Yen)` | Chuyển điểm sang `PayPayポイント運用` (`PayPay Point`) |
| `Money Sent` | 17 | `Amount Outgoing (Yen)` | Chuyển tiền P2P cho người khác |
| `Top-Up` | 16 | `Amount Incoming (Yen)` | Nạp tiền vào ví PayPay từ nguồn thẻ (`Credit VISA ••••`) |
| `Money Received` | 6 | `Amount Incoming (Yen)` | Nhận tiền P2P |
| `Refund` | 1 | `Amount Incoming (Yen)` | Hoàn tiền giao dịch |
| `Points, Balance Removed` | 1 | `Amount Outgoing (Yen)` | Thu hồi điểm khi có hoàn tiền (`Business Name = "-"`) |

- **Phân bố `Method` (897 dòng):**
  - `PayPay Point`: 480
  - `Credit VISA ••••`: 308
  - `PayPay Card VISA ••••`: 69
  - `PayPay Balance`: 40
- **Quan hệ `Transaction ID` (điểm cần đặc biệt chú ý):**
  - Mẫu 897 dòng có **644** ID riêng biệt. **393** ID xuất hiện một lần, **250** ID xuất hiện hai lần và **một** ID xuất hiện bốn lần. Cùng một ID có thể xuất hiện trên dòng thanh toán, hoàn tiền và các dòng biến động điểm liên quan.
  - Tổ hợp `(Transaction ID, Transaction Type, Method)` không trùng trong mỗi mẫu đã kiểm tra (897 dòng và 5 dòng).


### 2.3. Mẫu tiếng Nhật bổ sung

File tiếng Nhật kỳ 2025 có **1.137 dòng**. File dùng UTF-8 BOM, CRLF, 13 cột, ngày giờ có giây và hai cột tiền Yên với cùng quy ước ô trống `-`. Các cột dùng cho adapter gồm `取引日`, `出金金額（円）`, `入金金額（円）`, `取引内容`, `取引先`, `取引方法` và `取引番号`.

| `取引内容` | Số dòng | Chiều tiền |
| --- | ---: | --- |
| `支払い` | 537 | Ra |
| `ポイント、残高の獲得` | 459 | Vào |
| `チャージ` | 61 | Vào |
| `受け取った金額` | 30 | Vào |
| `送った金額` | 25 | Ra |
| `請求書払い` | 19 | Ra |
| `返金` | 2 | Vào |
| `ポイント、残高の取消` | 2 | Ra |
| `期間限定ポイントの期限切れ` | 2 | Ra |

- 116 khoản thanh toán kết hợp điểm với thẻ hoặc số dư ví trong một cột phương thức. Tổng các thành phần của cả 116 khoản bằng số tiền ra của dòng.
- Có 699 ID riêng biệt. 432 ID xuất hiện hai lần và hai ID xuất hiện bốn lần. Không thấy trùng tổ hợp ID, loại, ngày giờ, chiều và số tiền trong mẫu này.
- Mẫu tiếng Anh kỳ 2025 có 5 dòng. Không có ID giao nhau với mẫu tiếng Nhật, nên hai mẫu chưa thể xác nhận khóa chống trùng cho cùng giao dịch khi đổi ngôn ngữ.

---

## 3. Phân tích nguyên nhân gốc (từ lỗi chặn trực tiếp đến lỗi dây chuyền)

### Nguyên nhân 1 (Chặn 100% dòng ngay lập tức): `CsvTransactionReader.parseDate()` không hỗ trợ `yyyy/MM/dd HH:mm:ss`
- Tại `backend/src/main/java/kakeibo/contexts/dataportability/csv/infrastructure/CsvTransactionReader.java` (`parseDate`), parser chỉ thử Wareki (`令和...`) và 7 pattern chỉ có ngày (`yyyy-MM-dd`, `yyyy/MM/dd`, `yyyy.MM.dd`, `yyyy/M/d`, `yyyy-M-d`, `dd/MM/yyyy`, `M/d/yyyy`) bằng `LocalDate.parse(...)`.
- Mọi dòng trong PayPay CSV đều kèm giờ `HH:mm:ss`, nên `parseDate` trả về `null` và reject 100% dòng với lý do `invalid_date: '2026/11/16 12:37:03'`.

### Nguyên nhân 2: `ColumnAutoDetector.autoMapHeaders()` ghép sai sang cột đơn và bỏ sót các cột quan trọng
- Kiểm tra `column_mapping_json` lưu trong DB của cả 8 session thực tế:
  - `txnDateColumn = "Date & Time"`
  - `amountColumn = "Amount Outgoing (Yen)"`
  - `typeColumn = "Transaction Type"`
  - Toàn bộ `incomeAmountColumn`, `expenseAmountColumn`, `accountColumn`, `counterpartyColumn`, `noteColumn` đều là `null`.
- Lý do trong `ColumnAutoDetector.autoMapHeaders()`:
  - Chỉ khớp từ khóa `入金 | income | お預かり` và `出金 | expense | お支払い | お引出`, **không nhận `incoming` / `outgoing`**. Vì vậy `Amount Outgoing (Yen)` rơi vào nhánh `amountColumn` (khớp chữ `amount`), còn `Amount Incoming (Yen)` bị bỏ qua.
  - Không nhận `Method` -> `accountColumn`, không nhận `Business Name` -> `counterpartyColumn` / `noteColumn`.

### Nguyên nhân 3: Mapping một cột diễn giải ô trống của dòng tiền vào thành lỗi số tiền
- Trong `CsvTransactionReader.parseAmount()`, `CLEAN_AMOUNT_PATTERN` giữ lại dấu `-` (`[^0-9.-]`). Khi gặp giá trị `"-"` của PayPay, chuỗi sạch là `"-"` và `new BigDecimal("-")` ném `NumberFormatException`, trả về `null`.
- Nếu giữ mapping mặc định `amountColumn = "Amount Outgoing (Yen)"`, toàn bộ **290 dòng tiền vào** (`Points, Balance Earned`, `Top-Up`, `Money Received`, `Refund`) có `Amount Outgoing (Yen) = "-"` sẽ lỗi `invalid_amount: '-'`. Khi mapping đúng hai cột, nhánh đọc cột tiền vào có thể tiếp tục sau khi cột tiền ra trả `null`. Thiết kế PayPay cần coi `"-"` là ô trống và kiểm tra chiều tiền theo loại giao dịch.

### Nguyên nhân 4: `CsvTransactionReader.parseType()` không nhận diện các loại giao dịch PayPay
- `parseType()` chỉ nhận chuỗi chứa `transfer/振替/移動`, `income/収入/入金`, `expense/支出/出金`.
- Các giá trị `Payment`, `Invested`, `Money Received`, `Money Sent`, `Top-Up`, `Points, Balance Earned`, `Refund`, `Points, Balance Removed` đều trả về `null`.
- Ngay cả khi map đúng 2 cột `Amount Outgoing (Yen)` -> `expenseAmountColumn` và `Amount Incoming (Yen)` -> `incomeAmountColumn`, `resolveAmountAndType` vẫn gán `Top-Up` (nạp ví từ thẻ) thành `INCOME` và `Invested` (đầu tư điểm) thành `EXPENSE`, làm sai lệch báo cáo thu/chi nếu không có xử lý theo chuẩn PayPay.

### Nguyên nhân 5: Thiếu tài khoản nguồn. Luồng ghi cũng bỏ qua `counterparty`
- Truy vấn tài khoản của user trong `kakeibo-db` cho thấy user hiện có **0 account** (`accounts` = 0 rows), nhưng cả `accountColumn` lẫn `target_account_id` đều là `null` khi commit.
- Trong `CsvImportCommandService.commitImport()` & `resolveSourceAccountId()`, nếu `fallbackAccount == null` và `accountColumn == null`, dù bật `AUTO_CREATE` thì mọi dòng vẫn sẽ lỗi tiếp với `missing_account` ngay sau khi qua được bước parse ngày/tiền.
- Ngoài ra, `CsvImportCommandService.recordLedgerRow()` hiện chỉ gọi `RecordEntryCommand` với `note` và **bỏ qua `row.counterparty()`** (dù UI có dropdown chọn `counterpartyColumn`), khiến tên cửa hàng `Business Name` sẽ bị mất nếu chỉ map vào `counterpartyColumn`.

---

## 4. Kết luận

Hai file mẫu dùng CSV UTF-8 có BOM, CRLF và trường được đặt trong dấu ngoặc kép. Luồng import cần các thay đổi sau.
1. Hỗ trợ định dạng datetime (`yyyy/MM/dd HH:mm:ss`) và giá trị rỗng `"-"`.
2. Bộ nhận diện chuẩn PayPay (`auto-detect PayPay preset`) để map chính xác 2 cột tiền vào/ra, loại giao dịch PayPay, nguồn thanh toán (`Method`), đối tác/ghi chú (`Business Name`), và cảnh báo sớm khi thiếu tài khoản nguồn.
3. Quy tắc phân loại hợp lý cho điểm thưởng (`PayPay Point`), nạp ví (`Top-Up`), và chống trùng khi re-upload nhiều khoảng thời gian chồng lấn.

Kế hoạch thay luồng import tổng quát bằng tính năng CSV theo preset, cùng chính sách dành cho PayPay, nằm trong [thiết kế tính năng CSV](../../20_engineering/backend/csv-import-preset-design.md).
