# Mail Import MVP Design

**Trạng thái:** Đã duyệt để lập implementation plan
**Ngày:** 2026-08-09
**Phạm vi:** Mail Import MVP, mailbox Gmail trung tâm, Mercari là provider đầu tiên

## 1. Tóm tắt quyết định

Mail Import cho phép user chuyển tiếp email giao dịch đến một plus alias thuộc mailbox do
Kakeibo sở hữu, chủ động chạy import, review candidate và xác nhận trước khi tạo transaction.

Các quyết định đã chốt:

- MVP phục vụ self-host hoặc nhóm user nhỏ.
- Mailbox trung tâm được cấu hình bằng `MAIL_IMPORT_FORWARDING_MAILBOX`; tài liệu không nêu địa chỉ vận hành. Ví dụ khái niệm: `mail-import@example.invalid`.
- Mỗi user có một plus alias riêng với opaque `importId` khoảng 100-bit entropy.
- User không cấp OAuth Gmail cá nhân cho Kakeibo.
- User phải chủ động bấm import; không có Gmail watch, Pub/Sub hoặc mailbox polling định kỳ.
- Khoảng import hợp lệ là `2w`, `1m`, `3m`, tương ứng 14, 30, 90 ngày.
- Import tạo durable asynchronous run, không giữ HTTP request cho tới khi scan xong.
- Run tạo toàn bộ candidate hợp lệ trong giới hạn an toàn; UI phân trang để user review dần.
- Candidate là model riêng của Mail Import, không refactor PDF Import hoặc Receipt OCR vào một
  candidate framework dùng chung.
- Candidate có bốn trạng thái: `PENDING_REVIEW`, `DEFERRED`, `CONFIRMED`, `DISCARDED`.
- User có thể confirm, defer hoặc discard từng candidate hoặc tối đa 50 candidate đã chọn rõ
  ràng trong một bulk action.
- Mercari MVP hỗ trợ các notification type trong fixtures đã cung cấp, gồm iD, Mastercard, code,
  online, Mercard authorization và Apple Pay.
- Google Pay và các subject variant tương tự được phân loại từ `取引方法`/`決済方法` khi method
  đã nằm trong allowlist; method không biết vẫn là unsupported.
- `MERCARD_AUTHORIZATION` tạo transaction `pending`; các payment type còn lại tạo `posted`.
- Candidate và active transaction là nguồn dedup bền vững. Audit kỹ thuật và discarded
  candidate chỉ giữ trong import horizon 90 ngày.

## 2. Mục tiêu và ngoài phạm vi

### 2.1 Mục tiêu

- Nhập giao dịch Mercari từ email mà không truy cập mailbox cá nhân của user.
- Cung cấp onboarding forwarding có ownership rõ ràng và user chủ động xác nhận.
- Không tạo transaction từ dữ liệu parse khi user chưa review.
- Chống trùng khi cùng Gmail message hoặc provider event được thấy nhiều lần.
- Cho phép user tạo lại transaction từ candidate khi transaction trước đó bị xóa.
- Tách Gmail transport khỏi Mercari format để provider hoặc inbox adapter có thể thay đổi độc lập.
- Giữ dependency direction phù hợp modular monolith và Hexagonal Architecture hiện tại.

### 2.2 Ngoài phạm vi MVP

- OAuth vào Gmail cá nhân của user.
- Gmail watch, Pub/Sub, cron polling hoặc near-real-time import.
- Provider ngoài Mercari.
- Tự động tạo transaction.
- Settlement, refund, cancellation hoặc authorization reconciliation.
- Category inference hoặc mapping account theo payment method.
- Automatic snooze, reminder hoặc notification cho deferred candidate.
- Xóa email khỏi mailbox bằng Gmail API.
- Refactor PDF Import và Receipt OCR vào candidate framework chung.

## 3. Kiến trúc và ownership

Mail Import nằm trong bounded context `imports` nhưng có package độc lập:

```text
kakeibo.contexts.imports.mail
├── domain
│   ├── connection
│   ├── run
│   ├── message
│   └── candidate
├── application
│   ├── usecase
│   └── port
└── infrastructure
    ├── gmail
    ├── provider
    │   └── mercari
    ├── messaging
    └── persistence
```

```text
Mail Import UI
  -> MailImportController
      -> MailImportApplicationService
          -> connection and verification use cases
          -> create run + outbox event
              -> RabbitMQ consumer
                  -> ProcessMailImportRunUseCase
                      -> EmailInboxPort -> GmailInboxAdapter
                      -> MailImportProvider -> MercariProviderAdapter
                      -> message/run-item/candidate stores
          -> candidate review use cases
              -> MailTransactionCreationPort
                  -> CanonicalTransactionApplicationService
```

Boundary rules:

- `imports.mail` sở hữu connection, verification session, run, message audit, candidate và
  provider orchestration.
- Application/domain không phụ thuộc Gmail SDK, Mercari implementation, Spring Data hoặc JPA.
- Gmail types chỉ tồn tại trong `infrastructure.gmail`.
- Mercari template và trust policy là external-contract adapter dưới
  `infrastructure.provider.mercari`.
- Application sở hữu `EmailInboxPort`, `MailImportProvider` và
  `MailTransactionCreationPort`.
- Mail Import không truy cập Ledger repository/entity. Adapter của
  `MailTransactionCreationPort` gọi application boundary của Ledger.
- Không thay đổi contract hiện tại của PDF Import và Receipt OCR.

Mercari nằm ở infrastructure vì subject, header, labels và MIME template là contract do hệ
thống bên ngoài kiểm soát. Domain chỉ giữ invariant ổn định: candidate chỉ được tạo từ provider
result đã vượt qua authenticity validation.

## 4. Connection và forwarding verification

### 4.1 Import address

`importId` dùng unambiguous Base32, 20 ký tự, sinh bằng CSPRNG và không chứa user ID. Forwarding
address được dựng từ mailbox cấu hình:

```text
<mailbox-local>+<importId>@<mailbox-domain>
```

Mỗi user chỉ có một connection chưa bị `DISABLED` hoặc `ROTATED`. Rotation tạo connection mới,
giữ connection cũ cho audit và từ chối routing mail mới đến alias cũ.

### 4.2 Connection states

```text
ADDRESS_ISSUED
  -> SETUP_READY
  -> ACTIVE

Terminal/retired: DISABLED, ROTATED
```

- `ADDRESS_ISSUED`: Kakeibo đã phát alias duy nhất.
- `SETUP_READY`: Kakeibo đã nhận diện email từ Google, tự động xác thực thành công qua Java HttpClient và sẵn sàng quét import.
- `ACTIVE`: Kakeibo đã quan sát và nhập được ít nhất một provider mail hợp lệ qua alias.

### 4.3 Automated Verification flow

1. User tạo connection và copy forwarding address duy nhất.
2. User thêm address trong Gmail cá nhân (Settings > Forwarding); Gmail gửi verification email đến plus alias.
3. User bấm **"Kiểm tra kết nối"** trong Kakeibo.
4. Backend search mailbox trung tâm, yêu cầu alias khớp tuyệt đối, email gửi từ `forwarding-noreply@google.com` và đạt xác thực DKIM/DMARC.
5. Backend trích xuất link xác nhận Google (`https://mail-settings.google.com/mail/vf-...` hoặc `mail.google.com/mail/vf-...`), kiểm tra allowlist host an toàn.
6. Backend sử dụng `HttpGoogleVerificationClient` (`java.net.http.HttpClient`) gửi HTTP POST tự động để xác nhận liên kết forwarding với Google.
7. Khi Google trả về xác nhận thành công (`200 OK`), connection tự động chuyển trạng thái sang `SETUP_READY`. Giao diện Kakeibo ngay lập tức chuyển sang chế độ sẵn sàng quét và nhập email.
8. User tạo Gmail filter để tự động chuyển tiếp các email hoá đơn/giao dịch về địa chỉ Kakeibo.

## 5. Durable import run

### 5.1 Run lifetime

```text
QUEUED
  -> RUNNING
      -> SUCCEEDED
      -> PARTIAL
      -> FAILED_RETRYABLE
      -> FAILED_PERMANENT
      -> TIMED_OUT
```

Giới hạn MVP:

| Giới hạn | Giá trị |
|---|---:|
| API wait | Trả `202` ngay |
| Một worker slice | 60 giây hoặc 100 messages |
| Deadline toàn run | 10 phút từ lúc tạo |
| Message cap | 500 messages |
| Gmail retry | 3 lần với exponential backoff và jitter |
| Run history retention | 30 ngày |

Import window được cố định tại `requestStartedAt`:

```text
receivedBefore = requestStartedAt
receivedAfter  = requestStartedAt - selectedRange
```

Continuation dùng cùng `runId`, window và Gmail `nextPageToken`. Worker ghi continuation event
vào outbox nếu còn trang sau. Đây là continuation của một thao tác user-triggered, không phải
mailbox polling.

Hết 500 messages hoặc 10 phút chuyển run sang `PARTIAL`; UI phải yêu cầu user chọn range ngắn
hơn thay vì âm thầm bỏ message.

### 5.2 Transaction boundaries

- Create run và append outbox event cùng database transaction.
- Gmail network call và MIME parsing chạy ngoài database transaction.
- Mỗi message persist outcome trong transaction ngắn, độc lập.
- `mail_import_run_items` unique theo `(run_id, message_fingerprint)` để redelivery không cộng
  summary hai lần.
- Run summary được tổng hợp từ run items khi terminal.
- RabbitMQ redelivery và worker lease cho phép worker khác tiếp quản sau crash.

## 6. Gmail adapter

### 6.1 Inbox port

Application-owned contract không chứa Gmail types:

```java
public interface EmailInboxPort {
    EmailPage search(EmailSearchRequest request);
    ExternalEmailMetadata getMetadata(String externalMessageId);
    ExternalEmail getRawMessage(String externalMessageId);
}
```

`ExternalEmail` chứa Gmail message ID, `internalDate`, normalized delivery recipients, header
evidence, decoded subject, plain text và sanitized HTML text.

### 6.2 Query và batching

Adapter dùng query:

```text
deliveredto:<plus-alias> after:<epoch-seconds> before:<epoch-seconds>
```

Epoch seconds tránh cách Gmail diễn giải calendar date theo PST. Sau fetch, adapter vẫn kiểm tra
alias và `internalDate` chính xác.

Processing dùng hai bước:

1. Fetch metadata để kiểm tra routing, timestamp và message size.
2. Chỉ fetch `format=RAW` cho message nằm trong giới hạn.

Giới hạn:

- list page: 100 IDs;
- batch metadata/raw: tối đa 50 calls;
- raw message: tối đa 1 MiB;
- mỗi text part: tối đa 256 KiB;
- không tải attachment hoặc remote resource.

`gmail.readonly` là scope mục tiêu. Gmail OAuth client secret và refresh token thuộc server
secret store/environment, không lưu trong database.

## 7. Routing và authenticity

Routing xác định owner; authenticity xác định nguồn gửi. Hai kiểm tra độc lập và biết alias không
đủ để tạo candidate.

Routing resolver dùng normalized delivery evidence được khóa bởi technical spike. Không dùng
`To` làm nguồn duy nhất. Alias phải map tới một connection chưa rotated/disabled; failure tạo
`ROUTING_FAILED` và không gán message cho user.

Mercari bắt buộc:

1. normalized `From` thuộc allowlist;
2. trusted outer Gmail evidence có DKIM pass cho `mercari.jp`;
3. DMARC pass và aligned với `From`;
4. không có identity/header ambiguity.

SPF không bắt buộc vì forwarding có thể làm SPF fail. `Message-ID`, `X-Mailer`, `X-SendGroup`
và ARC chỉ là supporting signals. Body không được parse trước khi authenticity pass.

Trong năm sample hiện có, chỉ iD fixture chứa forwarding chain đầy đủ. Bốn sample còn lại khóa
parser behavior nhưng không chứng minh transport/authentication sau forwarding.

## 8. Mercari provider

### 8.1 Provider contract

```java
public interface MailImportProvider {
    ProviderProbeResult probe(ExternalEmail email);
    ProviderProcessingResult process(ExternalEmail email);
}
```

`process` trả một trong các outcome:

```text
PARSED
AUTHENTICITY_FAILED
UNSUPPORTED_MESSAGE_TYPE
PARSE_FAILED
```

### 8.2 Supported types

| Type | Required structure | Transaction status |
|---|---|---|
| `ID_PAYMENT` | iD subject + required payment labels | `posted` |
| `MASTERCARD_PAYMENT` | Mastercard subject + required payment labels | `posted` |
| `CODE_PAYMENT` | code-payment subject + required payment labels | `posted` |
| `ONLINE_PAYMENT` | online-payment subject + required payment labels | `posted` |
| `MERCARD_AUTHORIZATION` | Mercard authorization subject + required labels | `pending` |
| `APPLE_PAY_PAYMENT` | Apple Pay subject/body + required payment labels | `posted` |
| `GOOGLE_PAY_PAYMENT` | Google Pay subject/body variant + required payment labels | `posted` |

Classifier ưu tiên normalized subject; subject có suffix `お支払いがありました` có thể fallback sang
`取引方法`/`決済方法` trong body nếu method thuộc allowlist. Normalization dùng Unicode NFKC và
whitespace normalization.

Parser rules:

- ưu tiên `text/plain`;
- HTML chỉ là fallback và được chuyển thành text an toàn;
- amount dùng `BigDecimal`, currency `JPY`;
- thời gian Mercari parse trong `Asia/Tokyo`;
- provider transaction ID lấy từ `取引番号`;
- không suy đoán category;
- thiếu transaction field hoặc thiếu toàn bộ funding labels tạo `PARSE_FAILED`; thiếu từng funding
  label riêng lẻ được biểu diễn bằng zero;
- unknown template tạo `UNSUPPORTED_MESSAGE_TYPE`;
- không có fallback regex đoán amount/date.

`ポイント`, `残高`, `クレジット` được parse thành funding breakdown ở bất kỳ supported type nào
có label/value rõ ràng, không giới hạn riêng Online Payment.

## 9. Persistence model

### 9.1 Tables

| Table | Trách nhiệm |
|---|---|
| `mail_import_connections` | Alias, ownership và onboarding lifecycle |
| `mail_import_verification_sessions` | One-time verification capability, không raw URL |
| `mail_import_runs` | Window, status, lease, page token, retry và deadline |
| `mail_import_messages` | Canonical message audit trong 90 ngày |
| `mail_import_run_items` | Idempotent per-run outcome cho từng message |
| `mail_import_candidates` | Business candidate cho review/dedup/re-confirm |

Không tạo generic `import_candidates` vì repo hiện không có abstraction này và việc migrate PDF
Import/Receipt OCR nằm ngoài scope.

### 9.2 Candidate fields

`mail_import_candidates` lưu:

```text
id, user_id, source_message_id, source_message_fingerprint
provider, provider_message_type, provider_transaction_id
amount, currency, occurred_at, transaction_date
merchant, payment_method, funding_breakdown_json, note
account_id, category_id, posting_status
status, defer_reason, version, confirmation_generation
active_transaction_id, last_confirmed_transaction_id
created_at, updated_at, discarded_at
```

`provider_transaction_id` là `NOT NULL` cho năm supported types; thiếu `取引番号` là
`PARSE_FAILED`. `source_message_id` là nullable foreign key với `ON DELETE SET NULL` vì message
audit bị purge sau 90 ngày. Candidate giữ `source_message_fingerprint` để tạo Ledger source
metadata mà không cần giữ Gmail message record hoặc raw Gmail ID lâu hơn retention.

Immutable source identity:

- provider;
- provider message type;
- provider transaction ID.

Editable review data:

- amount;
- transaction date;
- merchant;
- account;
- category;
- note.

Account bắt buộc trước confirm, phải thuộc user và có currency `JPY`. Category tùy chọn nhưng nếu
có phải là expense category thuộc user. Confirmed candidate immutable cho tới khi source
transaction bị xóa.

Provider-event uniqueness:

```text
UNIQUE(user_id, provider, provider_message_type, provider_transaction_id)
```

Cùng provider transaction ID nhưng khác message type không tự động được coi là cùng lifecycle
event; settlement/refund reconciliation nằm ngoài MVP.

## 10. Candidate review lifecycle

```text
PENDING_REVIEW
  -> CONFIRMED
  -> DEFERRED
  -> DISCARDED

DEFERRED  -> PENDING_REVIEW | CONFIRMED | DISCARDED
DISCARDED -> PENDING_REVIEW, chỉ khi user chủ động reopen trước retention cleanup
```

- `PENDING_REVIEW`: mặc định sau parse.
- `DEFERRED`: user chưa quyết định hoặc source transaction đã bị xóa.
- `CONFIRMED`: đang liên kết với một active transaction.
- `DISCARDED`: bị loại khỏi default queue trong import horizon 90 ngày.

Không tự động snooze/resurface deferred candidate trong MVP.

### 10.1 Transaction creation

Confirm dùng `MailTransactionCreationPort`. Mapping:

```text
type                    = expense
amount                  = candidate.amount
currency                = JPY
txn_date                = candidate.transactionDate
counterparty_name       = candidate.merchant
posting_status          = pending cho authorization, posted cho payment
idempotency_key         = mail-candidate:<candidateId>:<generation>
source_type             = email
provider                = mercari
provider_transaction_id = provider event ID
provider_pending_id     = provider event ID cho authorization
source_row_hash         = SHA-256(mailbox_key + gmailMessageId)
raw_payload_json        = null
```

Confirm candidate và create transaction chạy trong cùng Spring/database transaction. Nếu một
bên thất bại, cả hai rollback.

### 10.2 Transaction deletion

Ledger delete hiện là soft-delete và chưa phát integration event. MVP bổ sung versioned event:

```java
public record TransactionDeletedV1(
    UUID eventId,
    UUID transactionId,
    UUID userId,
    OffsetDateTime deletedAt
) {}
```

Ledger append event vào outbox trong cùng transaction với soft-delete và balance update. Mail
Import consumer thực hiện conditional transition:

```text
CONFIRMED(activeTransactionId = deleted transaction)
  -> DEFERRED
     activeTransactionId = null
     lastConfirmedTransactionId = deleted transaction
     deferReason = SOURCE_TRANSACTION_DELETED
     confirmationGeneration += 1
     version += 1
```

Điều kiện transaction ID và status làm consumer idempotent và ngăn event cũ reopen candidate đã
được confirm sang transaction mới. Transaction không xuất phát từ Mail Import là no-op.

Khoảng eventual consistency ngắn không tạo duplicate: trước event candidate vẫn confirmed; sau
event cùng candidate trở thành deferred và có thể confirm lại.

## 11. Deduplication và retention

Một event được coi là duplicate nếu một trong các điều kiện đúng:

1. Gmail message fingerprint đã được thấy trong 90 ngày;
2. candidate `PENDING_REVIEW` hoặc `DEFERRED` đang tồn tại;
3. candidate `CONFIRMED` có `activeTransactionId`;
4. candidate `DISCARDED` chưa quá 90 ngày.

Không lưu provider-event tombstone vĩnh viễn. Candidate và active transaction là strong dedup
anchor; audit kỹ thuật chỉ tồn tại trong import horizon.

Retention:

| Dữ liệu | Retention |
|---|---:|
| Run và run items | 30 ngày |
| Verification session terminal/expired | 7 ngày |
| Gmail message audit/fingerprint | 90 ngày |
| Routing/auth/parse failure audit | 90 ngày |
| Discarded candidate | 90 ngày từ `discardedAt` |
| Pending/deferred candidate | Tới khi user quyết định hoặc xóa account |
| Confirmed candidate | Trong khi active transaction còn tồn tại |

Daily database maintenance job purge với điều kiện strict `< now - retention`; đây không phải
mailbox polling. Mailbox email không được tự động xóa trong MVP vì `gmail.readonly` không có quyền
modify mailbox.

Message audit chỉ giữ normalized routing/auth evidence, provider outcome và failure code cần cho
vận hành; không giữ raw headers/body.

## 12. API contract

### 12.1 Connection

```http
GET  /mail-import/connection
POST /mail-import/connection
POST /mail-import/connection/verification/check
POST /mail-import/connection/verification/{sessionId}/open
POST /mail-import/connection/setup-complete
POST /mail-import/connection/rotate
```

Create connection idempotent. Verification check trả `not found yet` như normal outcome. Open
endpoint chỉ dành cho dedicated BFF redirect route. Ownership luôn suy ra từ authenticated user.

### 12.2 Runs

```http
POST /mail-import/runs
GET  /mail-import/runs/{runId}
GET  /mail-import/runs?page=0&size=20
```

Request body chỉ nhận `2w`, `1m`, `3m`. Một connection chỉ có một non-terminal run.
Double-click trả run đang active với `reused=true`.

### 12.3 Candidates

```http
GET   /mail-import/candidates?status=PENDING_REVIEW&sort=transactionDate,desc&limit=50&cursor=...
GET   /mail-import/candidates/{candidateId}
PATCH /mail-import/candidates/{candidateId}
POST  /mail-import/candidates/{candidateId}/confirm
POST  /mail-import/candidates/{candidateId}/defer
POST  /mail-import/candidates/{candidateId}/discard
POST  /mail-import/candidates/{candidateId}/reopen
POST  /mail-import/candidates/bulk-confirm
POST  /mail-import/candidates/bulk-defer
POST  /mail-import/candidates/bulk-discard
```

Candidate list dùng cursor pagination để mutation không làm offset skip item. Default sort là mới
nhất trước; user có thể đổi cũ nhất trước. Mọi update/action gửi `expectedVersion`.

Bulk rules:

- tối đa 50 explicit candidate IDs;
- select-all chỉ chọn trang hiện tại và UI ghi rõ số lượng;
- confirm chỉ nhận candidate hợp lệ;
- defer/discard không yêu cầu account/category;
- mỗi candidate có transaction boundary riêng;
- một item lỗi không rollback item thành công;
- response `200` chứa outcome theo từng candidate.

### 12.4 Stable error codes

```text
MAIL_IMPORT_CONNECTION_NOT_READY
MAIL_IMPORT_VERIFICATION_NOT_FOUND
MAIL_IMPORT_VERIFICATION_EXPIRED
MAIL_IMPORT_RUN_ACTIVE
MAIL_IMPORT_GMAIL_UNAVAILABLE
MAIL_IMPORT_CANDIDATE_VERSION_CONFLICT
MAIL_IMPORT_CANDIDATE_NOT_REVIEWABLE
MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH
MAIL_IMPORT_LIMIT_EXCEEDED
```

Frontend localize theo code, không match raw backend message.

## 13. Frontend UX

Routes:

```text
/tools
  -> card Import from email

/tools/mail-import
  -> onboarding hoặc range/run/candidate queue

/tools/mail-import/candidates/[candidateId]
  -> review/edit/confirm detail

/tools/mail-import/history
  -> run history 30 ngày
```

Onboarding dùng bốn bước:

1. copy alias;
2. check verification email;
3. user chủ động confirm;
4. create Mercari filter và đánh dấu setup hoàn tất.

Import UI mặc định `2w`, hiển thị last imported time và poll run 2 giây lúc đầu, giảm xuống 5
giây cho run dài.

Candidate queue:

- tab `Chờ duyệt`, `Để sau`, `Đã xác nhận`, `Đã loại`;
- mobile cards và desktop comparison list/table theo data-table policy;
- tổng số candidate và stable cursor pagination;
- explicit `Chọn tất cả N mục trên trang này`, không có confirm-all 3 tháng;
- bulk apply account/category, confirm, defer hoặc discard;
- sau bulk mutation bỏ cursor cũ và reload từ đầu;
- inline recovery state cho missing account hoặc currency mismatch;
- transient success dùng `NotificationProvider`.

Ví dụ run 3 tháng tạo 160 unique candidate: user confirm 42, discard 3 và defer 5 thì default
queue còn 110 pending, 5 deferred, 3 discarded và 42 confirmed. Không có rule tự chọn 50 cũ
nhất hoặc mới nhất; bulk chỉ tác động IDs user đã chọn.

UI có translation keys cho tiếng Nhật, Việt và Anh. Mail Import là card dưới Tools, không trở
thành navigation cấp cao riêng.

## 14. Message outcomes và error semantics

Stable per-message outcomes:

```text
CANDIDATE_CREATED
DUPLICATE_MESSAGE
EXISTING_PENDING
EXISTING_DEFERRED
DUPLICATE_CONFIRMED
DISCARDED_RECENTLY
AUTHENTICITY_FAILED
UNSUPPORTED_PROVIDER
UNSUPPORTED_MESSAGE_TYPE
PARSE_FAILED
ROUTING_FAILED
MESSAGE_TOO_LARGE
FAILED_RETRYABLE
```

Authenticity, unsupported và parse failures không làm rollback candidate hợp lệ khác và không
biến toàn run thành infrastructure failure. Gmail list outage, exhausted retries, deadline hoặc
message cap mới quyết định `FAILED_RETRYABLE`, `TIMED_OUT` hoặc `PARTIAL`.

## 15. Security và privacy

- `MAIL_IMPORT_ENABLED=false` mặc định.
- Khi enable, startup validator yêu cầu mailbox address, OAuth client ID/secret và refresh token.
- Không hardcode mailbox hoặc credential trong source.
- Credential chỉ ở environment/secret store.
- Không log raw recipient, email body, verification URL, OAuth token, merchant hoặc provider
  transaction ID.
- Raw MIME chỉ tồn tại trong memory khi xử lý.
- Không render email HTML và không tải tracking pixel/resource.
- Candidate ownership luôn kiểm tra theo authenticated user.
- Metric labels không chứa user/message/candidate/transaction IDs hoặc merchant.
- Account deletion cascade Mail Import data của user.

## 16. Observability

Low-cardinality metrics:

```text
kakeibo_mail_import_runs_total{status,range}
kakeibo_mail_import_run_duration_seconds
kakeibo_mail_import_messages_total{provider,type,outcome}
kakeibo_mail_import_gmail_requests_total{operation,outcome}
kakeibo_mail_import_gmail_duration_seconds{operation}
kakeibo_mail_import_candidate_actions_total{action,outcome}
kakeibo_mail_import_verifications_total{outcome}
```

Structured logs chỉ chứa `runId`, internal `candidateId`, provider/type, outcome, attempt và
request correlation ID.

## 17. Testing strategy

### 17.1 Unit

- range enum và fixed window;
- connection/run/candidate state machines;
- retention cutoff;
- routing ambiguity;
- authenticity pass/fail matrix;
- năm Mercari classifiers/parsers;
- Unicode, amount, JPY và Asia/Tokyo normalization;
- unsupported/malformed MIME;
- transaction-deleted transition và confirmation generation.

### 17.2 Persistence/integration

- provider-event unique constraint;
- concurrent message processing;
- run lease takeover và redelivery;
- cursor pagination không skip sau mutation;
- concurrent confirm chỉ tạo một transaction;
- create run + outbox atomicity;
- confirm candidate + Ledger transaction atomicity;
- `TransactionDeletedV1` outbox và idempotent consumer;
- retention cleanup đúng boundary.

### 17.3 Gmail adapter contract

- `deliveredto:` + epoch query;
- list pagination và page token resume;
- batches tối đa 50;
- metadata-before-raw flow;
- OAuth refresh và revoked credential mapping;
- raw/part size limits;
- MIME decoding, duplicated headers và malformed messages.

### 17.4 API/frontend

- authorization isolation;
- stable API errors;
- optimistic version conflict;
- bulk partial outcomes;
- four-step setup;
- explicit current-page selection;
- defer/discard/reopen tabs;
- cursor reset sau mutation;
- notification và persistent recovery-state policy.

### 17.5 Architecture và production E2E

- ArchUnit ngăn application/domain phụ thuộc Gmail, JPA và Mercari implementation.
- Real plus alias onboarding và verification.
- Automatic Gmail filter forwarding, không manual-forward fixture giả.
- Năm Mercari types normalize đúng.
- Import lại không tạo duplicate.
- Xóa source transaction chuyển candidate sang deferred và cho phép re-confirm.

## 18. Technical spikes trước implementation chính

Các spike là acceptance gates có kết quả pass/fail, không phải quyết định sản phẩm còn mở:

1. Thu verification email thật và khóa exact sender/header/link flow.
2. Kiểm tra BFF-to-Google redirect trong browser mà không lộ URL qua React state/log.
3. Khóa outer trusted authentication evidence từ forwarded iD fixture.
4. Chạy Gmail API query thật với `deliveredto:` và epoch timestamps.
5. Xác nhận refresh token mailbox hoạt động sau backend restart.
6. Chạy automatic-forwarding E2E cho các Mercari type còn lại.

Nếu một spike không đạt, chỉ Gmail/verification/provider adapter design được điều chỉnh; candidate,
review, run, Ledger và dedup boundaries vẫn giữ nguyên.

## 19. Acceptance criteria

- User tạo/copy được plus alias không chứa user ID.
- User tự hoàn tất forwarding verification qua một Kakeibo action có ownership check.
- Chỉ user action mới tạo import run.
- Backend chỉ chấp nhận bốn range và không scan quá 90 ngày.
- Run durable, idempotent, có deadline/cap rõ ràng và không silently truncate.
- Năm sample Mercari được classify/parse đúng.
- Email thiếu authenticity evidence không tạo candidate.
- Candidate chỉ thuộc user được resolve từ alias.
- Import overlap hoặc redelivery không tạo candidate trùng.
- User review/edit rồi confirm, defer hoặc discard từng candidate/bulk tối đa 50.
- Candidate queue không skip item sau mutation.
- Mercard authorization tạo pending transaction.
- Transaction deletion reopen cùng candidate qua `DEFERRED`, không tạo candidate mới.
- Technical audit quá retention được purge; không có provider tombstone vĩnh viễn.
- Không lưu raw email, verification URL hoặc Gmail credential trong database.
- PDF Import và Receipt OCR behavior không đổi.
