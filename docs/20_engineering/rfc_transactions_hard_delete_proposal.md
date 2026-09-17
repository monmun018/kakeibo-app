# RFC: Transition Transactions from Soft Delete to Hard Delete

> **Trạng thái: proposal/reference.** Đây là đề xuất chưa được áp dụng và không phải contract của
> kiến trúc hiện hành. Luồng hiện tại vẫn dùng soft delete; mọi thay đổi hard delete cần issue và
> migration riêng.

## 1. Bối cảnh & Vấn đề (Context & Problem)
Hiện tại bảng `transactions` trong Kakeibo sử dụng cơ chế **Soft Delete** (`deleted_at TIMESTAMPTZ`):
- Khi xoá giao dịch, hệ thống cập nhật `deleted_at = NOW()`.
- Mọi câu truy vấn dữ liệu đều phải lọc `WHERE deleted_at IS NULL`.
- Khi xoá ví (Account) hoặc Danh mục (Category), hệ thống phải chạy qua bước kiểm tra/purge các soft-deleted transactions cũ để tránh vi phạm khoá ngoại.
- Sau thời gian dài sử dụng, bảng `transactions` bị tích lũy dữ liệu rác, gây phình dung lượng database và giảm hiệu năng index.

---

## 2. Mục tiêu Đề xuất (Proposed Objectives)
Chuyển đổi hoàn toàn cơ chế xoá giao dịch từ **Soft Delete** sang **Hard Delete (Xoá vĩnh viễn)**:
1. **Tối ưu hóa Database**: Giải phóng dung lượng và index ngay khi người dùng xoá giao dịch.
2. **Đơn giản hóa Query**: Loại bỏ điều kiện lọc `deleted_at IS NULL` ở tầng Repository và JPA queries.
3. **Quyền riêng tư (Right to be Forgotten)**: Đảm bảo dữ liệu người dùng yêu cầu xoá được loại bỏ triệt để khỏi hệ thống.
4. **Phù hợp chuẩn ngành (Industry Standard)**: Đồng bộ với cách xử lý của các app lớn như YNAB, Monarch Money, Money Lover.

---

## 3. Kiến trúc & Tác động Kỹ thuật (Technical Architecture & Impact)

```mermaid
flowchart TD
    A["User Request: Delete Transaction"] --> B["TransactionCommandService.deleteEntry()"]
    B --> C["1. Reverse Account Balance Impact"]
    C --> D["2. HARD DELETE from transactions table"]
    D --> E["3. Publish Outbox Event: TransactionDeletedV1"]
    E --> F["4. Trigger rebuildMonth() for Report Snapshots"]
    E --> G["5. Unlink OCR / Mail Import Candidates"]
```

### Chi tiết các bước thực hiện:
1. **Cân đối số dư tài khoản (Balance Reversal)**:
   - Trước khi xoá dòng record, tính toán đảo ngược `current.balanceImpact().reverse()` và cập nhật số dư ví `accounts.current_balance`.
2. **Xoá bản ghi (Hard Delete)**:
   - Thực thi `transactions.delete(current)` (lệnh `DELETE FROM transactions WHERE id = ...`).
   - Các bảng liên quan:
     - `transaction_source_metadata`: Tự động xoá theo via `ON DELETE CASCADE`.
     - `mail_import_candidates.confirmed_transaction_id`: Tự động set null via `ON DELETE SET NULL`.
     - `receipt_sessions.confirmed_transaction_id`: Tự động set null via `ON DELETE SET NULL`.
3. **Sự kiện bất đồng bộ & Báo cáo**:
   - Vẫn bắn sự kiện `TransactionDeletedV1` qua Outbox để kích hoạt `rebuildMonth()` vẽ lại biểu đồ báo cáo tháng.
4. **Chống lặp lệnh (Idempotency)**:
   - Bảng `ledger_commands` vẫn lưu lại `commandKey` để chặn các request bấm đúp.

---

## 4. Kế hoạch Migration & Dọn dẹp (Migration & Cleanup Plan)
- **Database Migration**:
  - Chạy lệnh dọn dẹp các giao dịch soft-deleted tồn đọng trước đây:
    ```sql
    DELETE FROM transactions WHERE deleted_at IS NOT NULL;
    ```
  - Xoá index `idx_transactions_deleted_at`.
  - (Tuỳ chọn) Bỏ hẳn cột `deleted_at` khỏi bảng `transactions`.
- **Backend Code**:
  - Cập nhật `TransactionCommandService.java`, `JpaTransactionRepository.java`, `TransactionJpaRepository.java`.
  - Loại bỏ các capability dọn soft-deleted transaction ở lifecycle của account/category khi hard
    delete đã được phê duyệt và triển khai.

---

## 5. Đánh giá Rủi ro & Giải pháp (Risks & Mitigation)
- **Rủi ro mất dữ liệu do bấm nhầm**:
  - *Giải pháp*: Frontend hiển thị modal xác nhận rõ ràng trước khi xoá (nếu cần), hoặc bổ sung tính năng "Ẩn giao dịch" (Hide) trong tương lai thay vì xoá nếu người dùng chỉ muốn ẩn khỏi báo cáo.
