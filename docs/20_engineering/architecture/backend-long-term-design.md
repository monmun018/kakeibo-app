# Thiết kế backend dài hạn

## Trạng thái

Đây là tài liệu định hướng kiến trúc dài hạn cho backend. Tài liệu không yêu cầu đổi package, API hoặc schema ngay lập tức; mọi thay đổi runtime phải có kế hoạch và kiểm chứng riêng.

## Mục tiêu

Giữ backend là một modular monolith dễ phát triển, trong đó DDD bảo vệ ownership dữ liệu và tính đúng của financial mutation. CQRS chỉ dùng khi read/write có nhu cầu khác nhau; Hexagonal không phải kiến trúc mặc định của hệ thống.

## Quyết định

- Backend tiếp tục là một Spring Boot deployment với PostgreSQL.
- `ledger` sở hữu account, category, budget và canonical transaction data. Account và transaction là các feature trong cùng ledger; không tách thành service triển khai riêng khi chưa có nhu cầu scale/ownership độc lập.
- Manual entry, import và receipt confirm phải hội tụ vào financial write contract. Một mutation tài chính commit nguyên tử transaction, balance effect, idempotency result và outbox bắt buộc.
- Reporting sở hữu read API và snapshot của mình; cách diễn giải transfer, soft delete, posting, split và baseline phải đến từ ledger read contract hoặc read view được công bố rõ.
- API contract, application contract, domain model, persistence model và provider DTO là các boundary khác nhau. Chỉ tạo mapper/record/interface khi boundary có semantics, lifecycle, technology volatility hoặc khả năng thay đổi độc lập.
- Query không bắt buộc load aggregate. Command/query không bắt buộc có class hoặc handler riêng nếu service đơn giản đáp ứng rõ contract.

## Mức kiến trúc theo khu vực

| Khu vực | Mức mặc định | Điều kiện tăng mức |
| --- | --- | --- |
| `ledger.transaction` | domain/policy + application transaction | invariant tiền tệ, transfer, idempotency, concurrency hoặc posting state |
| `ledger.account` | application service + persistence | baseline, balance rebuild, adjustment hoặc rule ownership phức tạp |
| `ledger.category` | CRUD service + persistence | hierarchy, direction rule hoặc lifecycle cần bảo vệ |
| `ledger.budget` | service + query/persistence | rollover, allocation, period state hoặc approval |
| `reporting` | query service + projection/snapshot | query nặng, historical consistency hoặc read workload khác biệt |
| `receipt` | workflow/state machine + integration clients | OCR/storage/network, retry, confirm idempotency |
| `imports` | staging/workflow + batch checkpoint | dedupe, partial commit, replay hoặc provider-specific parsing |
| `identity` | application security flow + controlled persistence | rotation, replay protection hoặc concurrent session mutation |

Mức kiến trúc có thể khác nhau giữa các khu vực. Folder shape không phải invariant; ownership, dependency direction và consistency contract mới là invariant.

## Financial write protocol

Application service xác thực actor và ownership. Domain/policy quyết định amount, currency, loại tác động và transition hợp lệ. Persistence/database bảo vệ unique key, foreign key, version/lock và transaction.

Protocol phải quy định rõ:

- delta balance được cập nhật atomic hoặc dưới row lock; transfer khóa nhiều account theo thứ tự ổn định;
- update/delete dùng version hoặc conflict detection, không ghi đè silently;
- cùng idempotency key khác payload bị từ chối; retry cùng payload trả kết quả đã commit;
- lỗi giữa chừng rollback toàn bộ mutation; retry transient chỉ retry cả operation;
- `current_balance` là dữ liệu dẫn xuất, có đối soát và rebuild có kiểm soát từ baseline + canonical transactions.

Phase runtime đầu tiên thực hiện contract này bằng row lock trên các account bị mutation tác động,
khóa theo thứ tự UUID ổn định cho transfer và dùng `FOR UPDATE` khi import đọc facts cuối cùng.
`@Version` vẫn giữ vai trò phát hiện conflict ở aggregate; lock không biến repository thành một
template port/adapter mới.

Đây là contract cần được kiểm chứng bằng PostgreSQL/Testcontainers; `@Transactional` đơn lẻ không thay thế chiến lược locking hoặc retry.

## Read contract

Ledger cung cấp các projection/aggregate đã áp dụng quy tắc tài chính. Reporting gọi read contract này và chỉ sở hữu cách trình bày, cache hoặc snapshot. Query trực tiếp bảng ledger chỉ được chấp nhận khi đó là read view/schema contract được migration và integration test bảo vệ.

Read thông thường dùng dữ liệu đã commit trên primary để giữ read-your-writes. Snapshot bất đồng bộ phải có mốc dữ liệu và không được dùng cho quyết định cần chính xác tức thì.

## Guardrail

Các mục tiêu để bổ sung và duy trì architecture checks gồm:

- module khác không truy cập persistence nội bộ của module sở hữu;
- application/controller không bypass boundary đã công bố;
- domain không phụ thuộc HTTP hoặc external SDK; dependency framework trong application/persistence phải không đi vào business rule;
- external SDK chỉ xuất hiện ở integration package/service, không lan vào domain rule;
- không có dependency cycle giữa các module;
- mỗi rule ghi rõ khu vực áp dụng và invariant/dependency được bảo vệ.

ArchUnit không dùng để ép mọi khu vực có cùng `domain/application/infrastructure/port/adapter` tree. Static checks cho source style, như import/FQCN, là guardrail riêng và không thay thế architecture checks.

## Rollout

1. Khóa contract bằng unit, integration và concurrency tests trước khi đổi package/runtime.
2. Pilot một CRUD khu vực (`category`) và một financial/workflow khu vực (`transfer` hoặc `receipt confirm`).
3. Tách PR di chuyển/đổi tên khỏi PR đổi behavior hoặc schema.
4. Chỉ thêm projection, read view, process boundary, interface hoặc service riêng sau khi profiling/ownership/technology volatility chứng minh cần thiết.

### Pilot đã thực hiện

`ledger.category` là CRUD pilot đầu tiên. Category application giữ nguyên service/domain đơn giản và gọi
`TransactionCategoryUsage`, một capability contract do transaction application sở hữu. JPA implementation
nằm trong `ledger.transaction.infrastructure.persistence`, vì transaction feature sở hữu việc kiểm tra và
dọn dẹp transaction. Architecture check bảo vệ category không truy cập transaction persistence trực tiếp.

Pilot này không tạo `port/in`, `port/out` hoặc adapter tree mới; contract chỉ tồn tại vì nó biểu đạt một
capability xuyên feature có ownership rõ ràng.

Tài liệu hiện trạng phải được đọc cùng tài liệu này: hiện trạng mô tả code đang có; tài liệu này mô tả quyết định đích.
