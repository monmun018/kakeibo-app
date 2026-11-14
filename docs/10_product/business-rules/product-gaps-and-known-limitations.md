# Khoảng Trống Sản Phẩm Và Giới Hạn Đã Biết

## Mục đích
- Ghi lại các khoảng trống quan trọng và các giới hạn của sản phẩm mà người dùng có thể thấy từ trạng thái repository hiện tại.

## Phạm vi
- Bao phủ các vùng sản phẩm chưa hoàn thiện và các khoảng trống về mức sẵn sàng vận hành có ảnh hưởng đến hành vi đã bàn giao.
- Nguyên nhân kỹ thuật gốc được liên kết sang tài liệu kỹ thuật thay vì lặp lại ở đây.

## Các khoảng trống hiện tại

### Receipt OCR phụ thuộc cấu hình và kết quả kiểm chứng của release
- Khả năng nhận dạng thực tế phụ thuộc OCR profile và dịch vụ được cấu hình. Cấu hình Spring mặc định dùng adapter `noop`, còn manifest production chọn `self-host` theo mặc định.
- Khi đánh giá một release, kiểm tra profile và kết quả smoke hoặc acceptance của chính cấu hình được triển khai. Xem [hồ sơ kiểm chứng Receipt OCR](../../30_operations/receipt-ocr-validation/README.md).

### Độ bao phủ của PDF import chưa đầy đủ
- Suica là profile được hỗ trợ rõ ràng nhất.
- Các định dạng PDF transit khác vẫn còn dở dang hoặc mới ở mức placeholder.

### Automation mới ở mức kế hoạch
- Tài liệu navigation/design có nhắc automation như phạm vi tương lai.
- Đây chưa phải là tính năng đã bàn giao cho người dùng.

### Việc hardening rollout của ledger còn chưa hoàn tất
- Bằng chứng rollout và các tác vụ reconciliation chưa được khép kín hoàn toàn trong checklist thực thi cũ.
- Điều này ảnh hưởng đến mức độ tự tin khi go-live, không phải đến ý tưởng sản phẩm cốt lõi.

### Hardening về test và vận hành vẫn chưa hoàn chỉnh
- Một số kiểm tra tích hợp, idempotency, concurrency, và migration quan trọng vẫn còn thiếu hoặc chưa đầy đủ.

## Cần xác nhận
- Có nên mô tả import theo bề mặt người dùng là chỉ hỗ trợ Suica trong giai đoạn hiện tại hay không.

## Tài liệu liên quan
- [Dashboard và dữ liệu tổng quan](../../20_engineering/frontend/dashboard-actionable-overview-spec.md)
- [capability-map.md](../domain/capability-map.md)
- [receipt-and-imports-technical-debt.md](../../20_engineering/backend/receipt-and-imports-technical-debt.md)
