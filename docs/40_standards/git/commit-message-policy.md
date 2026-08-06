# Quy Tắc Commit Message

## Mục đích

- Giữ lịch sử commit dễ đọc, tìm kiếm và review.
- Đồng bộ ý định commit với branch và phạm vi pull request.

## Định dạng

- Mặc định dùng `<type>(<scope>): <summary>`.
- Có thể dùng `<type>: <summary>` khi thực sự không có scope phù hợp.
- Viết thường, trừ proper noun hoặc identifier bắt buộc giữ nguyên.
- Dùng thì hiện tại và mô tả commit thực hiện điều gì.
- Summary nên ngắn gọn, thường không quá 72 ký tự, và không kết thúc bằng dấu chấm.

## Type được phép

- `feat`: capability hoặc hành vi mới.
- `fix`: sửa lỗi hoặc regression.
- `refactor`: đổi cấu trúc mà không chủ ý đổi hành vi.
- `docs`: chỉ thay đổi tài liệu.
- `chore`: tooling, dependency, config, cleanup hoặc maintenance.
- `test`: chỉ thêm hoặc sửa test.
- `perf`: cải thiện hiệu năng.
- `build`: thay đổi packaging hoặc dependency system.
- `ci`: thay đổi workflow hoặc automation.

## Scope

- Ưu tiên scope ngắn như `frontend`, `backend`, `receipt-ocr`, `api`, `docs`, `auth` hoặc `infra`.
- Khi commit chạm nhiều khu vực, chọn bề mặt bàn giao chính.
- Không đưa ticket ID hoặc tên tác giả vào scope nếu team chưa có quy ước đó.

## Summary

- Bắt đầu bằng động từ như `add`, `fix`, `align`, `remove`, `rename` hoặc `refactor`.
- Mô tả đủ cụ thể để hiểu mục đích mà không cần mở diff.

## Ví dụ phù hợp

- `feat(frontend): add budget editor shortcuts`
- `fix(backend): validate jwt settings on startup`
- `refactor(receipt-ocr): simplify audit trail mapping`
- `docs(repo): reorganize Vietnamese documentation`
- `chore(infra): align local compose overrides`
- `test(api): cover transaction import validation`

## Không dùng

- `update stuff`
- `fix bug`
- `WIP`
- `feat: changes`
- `frontend: update page`
- `docs(repo): Added commit rule.`

## Đồng bộ với pull request

- Giữ commit tập trung để lịch sử pull request kể được câu chuyện rõ ràng.
- Type chính của branch và commit nên thống nhất.
- Squash hoặc dọn lịch sử nhiễu trước khi merge nếu các commit trung gian không còn phản ánh kết quả cuối.
