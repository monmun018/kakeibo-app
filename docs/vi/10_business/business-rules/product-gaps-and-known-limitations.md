# Khoảng Trống Sản Phẩm Và Giới Hạn Đã Biết

## Mục đích
- Ghi lại các khoảng trống quan trọng và các giới hạn của sản phẩm mà người dùng có thể thấy từ trạng thái repository hiện tại.

## Phạm vi
- Bao phủ các vùng sản phẩm chưa hoàn thiện và các khoảng trống về mức sẵn sàng vận hành có ảnh hưởng đến hành vi đã bàn giao.
- Nguyên nhân kỹ thuật gốc được liên kết sang tài liệu kỹ thuật thay vì lặp lại ở đây.

## Các khoảng trống hiện tại

### Dashboard vẫn mang tính beta
- Dashboard hiện vẫn dựa nhiều vào hành vi kiểu mock trong frontend hiện tại.
- Người dùng nên coi nó là chưa hoàn chỉnh so với các màn hình reporting.

### Receipt OCR chưa sẵn sàng production
- Luồng này đã được thiết kế và triển khai một phần.
- Cấu hình OCR/parser mặc định trong codebase hiện tại vẫn còn mang tính placeholder.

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
- Có nên tiếp tục để hành vi mock của dashboard xuất hiện trong tài liệu sản phẩm hay chuyển nó sang release note nội bộ.
- Có nên mô tả import theo bề mặt người dùng là chỉ hỗ trợ Suica trong giai đoạn hiện tại hay không.

## Tài liệu liên quan
- [capability-map.md](../use-cases/capability-map.md)
- [receipt-and-imports-technical-debt.md](../../20_technical/backend/receipt-and-imports-technical-debt.md)
