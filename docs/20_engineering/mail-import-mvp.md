# Mail Import MVP

## Vận hành và ranh giới

Mail Import là luồng import thủ công, provider-extensible. Gmail là mailbox adapter hiện tại và Mercari là provider đầu tiên; parsing, authenticity và policy của Mercari không thuộc application/domain core. Người dùng phải khởi tạo run từ UI/API; worker chỉ xử lý run đã được queue và continuation bền vững của chính run đó. Không có mailbox polling nền theo lịch.

Run giữ lease/fence và xử lý I/O ngoài transaction dài. Redelivery, run chồng lấn và duplicate provider event phải hội tụ về một candidate; confirm dùng version và idempotency key để chỉ tạo một Ledger transaction. Khi Ledger transaction bị xoá, event `ledger.transaction.deleted.v1` chỉ defer candidate đang trỏ tới transaction đó; delivery lặp là no-op và re-confirm dùng generation mới.

## Cấu hình

Chỉ cấu hình bằng biến môi trường; không đưa giá trị bí mật vào repository, log hay evidence:

- `MAIL_IMPORT_ENABLED`
- `MAIL_IMPORT_MAILBOX_ADDRESS`
- `MAIL_IMPORT_OAUTH_CLIENT_ID`
- `MAIL_IMPORT_OAUTH_CLIENT_SECRET`
- `MAIL_IMPORT_OAUTH_REFRESH_TOKEN`
- `MAIL_IMPORT_VERIFICATION_ALLOWED_HOSTS`

RabbitMQ dùng cấu hình chung `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST`. BFF verification redirect dùng `BFF_SHARED_SECRET` theo contract BFF hiện có.

## Retention, dedup và observability

- Audit message fingerprint và dedup evidence được giữ 90 ngày. Không log raw mail, OAuth token, address đầy đủ, subject/body hoặc provider payload.
- Candidate provider event được unique theo user/provider/type/provider-transaction-id; message fingerprint dedup trong run ngăn redelivery tạo thêm outcome.
- Metrics chỉ dùng bounded, an toàn label: provider/type/outcome đã chuẩn hoá, failure class và operation. Không dùng user ID, email, alias, message ID, transaction ID, cursor hay exception text làm label.
- Log ghi run/candidate IDs khi cần truy vết nội bộ nhưng phải redact dữ liệu mailbox và nội dung email.

## External release gates

Deterministic integration test không chứng minh integration với Google. Trước release cần sáu gate tách biệt, với mailbox/test account và browser session được uỷ quyền riêng:

1. Verification message đến đúng alias và connection trở thành ready.
2. BFF/browser redirect chỉ theo redirect path được phép.
3. iD/authentication evidence đáp ứng policy tin cậy.
4. Epoch query lấy đúng historical window, không bỏ/trùng trang.
5. OAuth refresh vẫn hoạt động sau restart.
6. Automatic forwarding bao phủ năm loại Mercari: ID payment, Mastercard payment, code payment, online payment và Mercard authorization.

Nếu chưa có uỷ quyền, ghi `NOT EXECUTED — authorization not granted`; không gọi đó là Gmail production-E2E pass. PDF Import là luồng riêng; xem [transaction-import-api.md](api/transaction-import-api.md), không suy diễn candidate dùng chung.
