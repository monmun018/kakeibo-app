# Java Javadoc Convention Design

## Trạng thái

Thiết kế đã được thống nhất để bổ sung quy ước Javadoc vào `AGENTS.md` và áp dụng có giới hạn cho production Java files được thêm hoặc sửa trong PR #37.

## Quy ước

- Mọi class, interface, enum và record phải có Javadoc mô tả trách nhiệm hoặc boundary mà type sở hữu.
- Mọi public/protected method và constructor phải có Javadoc.
- Method/constructor package-private hoặc private phải có Javadoc khi chứa business rule, side effect, transaction/locking, mapping không hiển nhiên hoặc orchestration cần giải thích.
- Javadoc phải mô tả intent, contract và constraint; không chỉ lặp lại tên type/method.
- Dùng `@param`, `@return` và `@throws` khi thông tin đó giúp caller hiểu contract.
- Override hiển nhiên có thể dùng `{@inheritDoc}`. Accessor do Lombok/compiler sinh không cần khai báo thủ công chỉ để thêm Javadoc.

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
