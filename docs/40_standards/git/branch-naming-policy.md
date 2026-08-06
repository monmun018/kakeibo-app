# Quy Tắc Đặt Tên Branch

## Mục đích

- Giữ tên branch nhất quán giữa backend, frontend, OCR, tài liệu và vận hành.
- Giúp lịch sử Git, pull request và quá trình phân loại release dễ theo dõi.

## Branch gốc

- Branch thông thường được tạo từ `master`.
- Branch `hotfix/*` được tạo từ commit đang chạy production, hoặc từ `master` khi production đã đồng bộ.

## Định dạng

- Dùng `<type>/<scope>-<short-description>`.
- Chỉ dùng chữ thường, ASCII và kebab-case.
- Không dùng khoảng trắng, dấu gạch dưới hoặc ký tự có dấu.
- Phần mô tả nên cụ thể và dài từ 2 đến 5 từ.

## Type được phép

- `feat`: thêm capability hoặc hành vi mới cho người dùng.
- `fix`: sửa lỗi hoặc regression.
- `refactor`: cải thiện cấu trúc mà không chủ ý đổi hành vi.
- `chore`: tooling, dependency, config, cleanup hoặc maintenance.
- `docs`: thay đổi chỉ liên quan tài liệu.
- `test`: thêm hoặc sửa test.
- `hotfix`: sửa production khẩn cấp.
- `spike`: điều tra hoặc prototype có giới hạn thời gian.

## Scope

- Dùng scope nhỏ nhất có ý nghĩa, ví dụ `frontend`, `backend`, `receipt-ocr`, `api`, `docs`, `infra`, `auth` hoặc `ledger`.
- Nếu thay đổi đi qua nhiều khu vực, chọn bề mặt bàn giao chính thay vì liệt kê nhiều scope.
- Không dùng tên cá nhân trong branch.

## Ví dụ phù hợp

- `feat/frontend-budget-editor`
- `fix/backend-jwt-startup-validation`
- `refactor/receipt-ocr-audit-trail`
- `docs/documentation-structure`
- `chore/infra-compose-debug`
- `test/api-transaction-import`
- `hotfix/backend-login-timeout`
- `spike/frontend-calendar-performance`

## Không dùng

- `quy/fix-ui`
- `feature/new-budget-page`
- `fix/bug`
- `frontend-ocr-change`
- `feat/frontend/add budget page`
- `feat/front_end-budget`

## Đồng bộ với pull request

- Mỗi branch chỉ nên phục vụ một deliverable.
- `type` của branch thường phải thống nhất với Conventional Commit chính của pull request.
- Nếu phạm vi thay đổi đáng kể, đổi tên branch trước khi mở hoặc cập nhật pull request.
