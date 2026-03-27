# Transactions Rapid Capture UX Spec v1

## 1. Objective
- Chuyển `transactions/new` từ mô hình "form batch" sang mô hình "ghi chép siêu nhanh" (sequential capture).
- Giảm thời gian nhập liên tiếp nhiều giao dịch trong cùng ngày.
- Tăng độ chắc chắn trạng thái đã lưu (financial certainty).

## 2. Context
Hiện UI đang thiên về data-entry form (ERP style): nhiều trường hiển thị cùng cấp, nhấn mạnh "dòng" thay vì "giao dịch", và save flow chưa đủ rõ ràng cho người dùng tài chính cá nhân.

Kỳ vọng mới: người dùng nghĩ theo nhịp:
1. Bao nhiêu tiền?
2. Là khoản gì?
3. Từ tài khoản nào?
4. Lưu và nhập tiếp ngay.

## 3. Scope
### In scope
- Thiết kế lại màn `/transactions/new` theo `Rapid Mode` mặc định.
- Tối ưu layout để nhập nhanh bằng bàn phím + chuột tối thiểu.
- Hiển thị trạng thái lưu rõ ràng trên từng transaction item.

### Out of scope (v1)
- Thay đổi schema backend.
- Đồng bộ offline đầy đủ (queue bền vững qua reload).
- Chỉnh sửa màn lịch sử `/transactions`.

## 4. Problems To Solve
1. Trọng tâm sai: UI ưu tiên form thay vì nhịp nhập.
2. "Dòng #1" là abstraction kỹ thuật, không phải mental model người dùng.
3. Trạng thái lưu chưa đủ rõ (risk với ứng dụng tài chính).
4. Khoảng cách thao tác dài (cursor travel lớn).
5. Trường ghi chú và summary gây nhiễu ở thời điểm nhập.

## 5. Design Principles
- `Transaction-first`: mỗi mục là một khoản giao dịch hoàn chỉnh.
- `Speed-first`: thao tác chính trong một vùng tương tác cố định.
- `Certainty-first`: luôn biết chính xác trạng thái đã lưu/chưa lưu.
- `Low-noise`: chỉ hiển thị thông tin cần cho bước hiện tại.

## 6. Target Interaction Model
### 6.1 Primary mode
- Mặc định vào `Rapid Mode`.
- Một composer chính để nhập 1 giao dịch tại một thời điểm, lưu xong tự chuẩn bị giao dịch kế tiếp.

### 6.2 Input order (visual + keyboard)
1. `Số tiền (CURRENCY)` - field nổi bật nhất.
2. `Danh mục` - quick chips/icon.
3. `Tài khoản` - secondary.
4. `Loại` (thu/chi/chuyển khoản) - icon compact.
5. `Ghi chú` - collapsed mặc định, mở khi cần.

### 6.3 Save behavior
- `Enter` tại amount hoặc composer => `Save & Next`.
- Sau save thành công:
  - clear `amount`, `note`;
  - giữ `category/account/type` gần nhất để tăng tốc nhập liên tiếp;
  - focus quay lại amount.

### 6.4 Saved feed
- Hiển thị danh sách "vừa nhập" ở dưới composer (transaction cards).
- Mỗi card có trạng thái:
  - `Saving...`
  - `Saved`
  - `Failed` + `Retry`
- Không dùng nhãn "Dòng #N".

## 7. Information Architecture (Screen)
```text
[Header: Date + mode]
[Rapid Composer]
  Amount (primary)
  Category (quick pick)
  Account (secondary)
  Type (icon toggle)
  Note (optional)
  [Save & Next]

[Recent Captured Feed]
  Transaction card #latest
  Transaction card #older
```

## 8. Component & State Design
### 8.1 Components
- `RapidCaptureComposer`
- `CaptureTypeToggle` (icon-only + tooltip)
- `CategoryQuickPick`
- `RecentCapturedList`
- `TransactionItemStateBadge`

### 8.2 State model
- `draft`: `{ amount, categoryId, accountId, type, note, txnDate }`
- `draftPolicy`: giữ `category/account/type` sau save, reset `amount/note`.
- `submissionQueue`: danh sách item đang lưu hoặc lỗi.

### 8.3 UX rules
- Khi save đang chạy, composer vẫn cho nhập tiếp nếu dùng queue (phase 2).
- Nếu backend fail: item fail không block toàn màn; cho `Retry` cục bộ.

## 9. API Strategy
### v1 (không đổi backend)
- Thu/chi: `POST /transactions`
- Chuyển khoản: `POST /transactions/transfer`
- Xử lý client-side per-item bằng `Promise` + optimistic card status.

### v2 (tối ưu)
- Xem xét endpoint batch `POST /transactions/batch` để giảm round-trip.

## 10. Micro-interactions
- Type toggle icon-only, compact, tooltip khi hover/focus.
- Save button states:
  - `Processing...` (spinner)
  - `Saved` (check)
  - quay lại `Save & Next`.
- Success flash nhẹ trên card mới lưu trong ~2-3s.

## 11. Rollout Plan
### Phase 1: Rapid mode foundation
- Composer 1 giao dịch + Save & Next.
- Feed dưới composer với state rõ ràng.
- Bỏ noise: summary đầu trang, row abstraction.

### Phase 2: Throughput improvements
- Keyboard shortcuts (category quick key, account quick switch).
- Retry per-item.
- Tối ưu focus management.

### Phase 3: Reliability enhancements
- Queue bền vững theo session/local storage (nếu cần).
- Telemetry đầy đủ cho performance và error rate.

## 12. Metrics (Success)
- Median time tạo 1 giao dịch giảm >= 40%.
- Số click trung bình / giao dịch <= 2 (không tính typing).
- Save success visibility: 100% item có trạng thái rõ.
- Tỷ lệ lỗi do nhập nhầm account/category giảm theo tuần.

## 13. Acceptance Criteria
- Người dùng nhập liên tiếp >= 10 giao dịch mà không rời vùng composer.
- Sau mỗi save thành công, con trỏ quay lại amount trong <= 150ms.
- Không còn nhãn "Dòng #" trong rapid flow.
- Trạng thái từng giao dịch luôn quan sát được (`Saving/Saved/Failed`).

## 14. Risks & Mitigations
- Risk: thay đổi lớn gây lạ với user cũ.
  - Mitigation: giữ fallback "Batch mode" sau feature flag.
- Risk: tăng request count khi save từng item.
  - Mitigation: debounce nhẹ + cân nhắc batch endpoint v2.

## 15. Open Questions
1. Có giữ song song `Batch Mode` trong v1 hay chuyển hẳn sang rapid?
2. `Undo` nên hỗ trợ trong bao lâu sau khi lưu (5s/10s)?
3. Có cần hotkeys mặc định cho category top 5 ngay phase 1 không?
