# Java Javadoc Convention Design

## Trạng thái

Thiết kế đã được thống nhất để bổ sung quy ước Javadoc vào `AGENTS.md` và áp dụng có giới hạn cho production Java files được thêm hoặc sửa trong PR #37.

## Quy ước

- Mọi public class, interface, enum và record phải có Javadoc mô tả responsibility, abstraction hoặc boundary mà type sở hữu.
- Mọi public/protected method và constructor không trivial phải có Javadoc mô tả contract mà caller cần biết.
- Method/constructor package-private hoặc private phải có Javadoc khi chứa business rule, side effect, transaction/locking, concurrency, mapping không hiển nhiên hoặc orchestration cần giải thích.
- Javadoc phải ưu tiên intent, contract, invariant, side effect và constraint, không lặp lại tên type/method hoặc implementation.
- Dùng `@param`, `@return`, `@throws` khi chúng cung cấp thông tin mà signature/type system không thể hiện rõ.
- Method override có contract không thay đổi có thể dùng `{@inheritDoc}` hoặc không viết Javadoc nếu contract từ supertype đã đầy đủ.
- Getter/setter/accessor hiển nhiên, Lombok-generated member và record accessor không cần Javadoc riêng nếu không có contract bổ sung.

Quy ước tránh tạo tài liệu chỉ diễn đạt lại signature, ví dụ Javadoc “Returns the user ID” cho một accessor `userId()` không có contract bổ sung.

## Phạm vi PR #37

- Áp dụng quy ước lên production Java files xuất hiện trong diff `origin/master...HEAD` của PR #37.
- Không sửa test chỉ để thêm Javadoc.
- Không mở rộng sang production files cũ ngoài diff.
- Không thêm Checkstyle hoặc CI enforcement trong PR này.
- Nội dung Javadoc không được làm thay đổi runtime behavior, API, schema hoặc messaging contract.

## Kiểm tra

- Rà soát diff để bảo đảm các type và public/protected member thuộc phạm vi có Javadoc.
- Chạy Spotless, toàn bộ backend tests và build.
- Giữ nguyên hai PDF tests bị skip khi thiếu `sample.pdf`.
