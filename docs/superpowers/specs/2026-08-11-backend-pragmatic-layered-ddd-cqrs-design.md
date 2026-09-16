# Backend Pragmatic Layered DDD + CQRS Design

**Issue:** [#46 Package naming standardization](https://github.com/monmun018/kakeibo-app/issues/46)

## Mục tiêu

Refactor toàn bộ backend từ cách tổ chức nhấn mạnh Hexagonal Architecture sang pragmatic
Layered DDD + CQRS. Source code phải dễ điều hướng hơn, tên package/class phải phản ánh business
capability và responsibility hiện tại, business rule phải có owner rõ, và các abstraction chỉ tồn
tại khi bảo vệ một boundary có ý nghĩa.

Đây là một refactor toàn backend trên một branch và một pull request. Thay đổi được chia thành ba
phase và các commit reviewable; mỗi phase vẫn phải compile và có focused tests pass.

## Phạm vi và ràng buộc

- Chuẩn hóa package và class naming trong toàn bộ `backend`.
- Xử lý code smell và architectural risk được nêu trong issue #46, không chỉ đổi tên cơ học.
- Chuyển tài liệu canonical và ArchUnit sang pragmatic Layered DDD + CQRS.
- Giữ nguyên HTTP endpoint, request/response shape, authorization behavior, HTTP status và error
  code hiện có.
- Giữ nguyên database schema; package/model refactor không tạo Flyway migration.
- Giữ nguyên transaction, balance, import, receipt và reporting semantics.
- Không thêm event sourcing, message bus cho mọi command, read database riêng hoặc framework
  modularity mới.
- Không giữ compatibility bridge cho package/class Java cũ vì backend chưa production.

## Các phương án đã cân nhắc

### Feature-first pragmatic Layered DDD

Bounded context và feature là trục điều hướng chính. Mỗi feature chỉ có các layer thực sự cần và
CQRS được áp dụng theo use case. Đây là phương án được chọn vì giảm ceremony nhưng vẫn giữ domain
ownership và dependency direction rõ.

### Layer-first trong mỗi bounded context

Mọi feature dùng chung các package `application`, `domain` và `infrastructure` lớn. Cách này đơn
giản lúc đầu nhưng làm các context lớn như Ledger, Receipt và Mail Import khó điều hướng, nên không
được chọn.

### Vertical slice theo từng use case

Mỗi command/query có package và handler riêng. Cách này cô lập use case tốt nhưng dễ tạo class
explosion, lặp policy và phân mảnh ubiquitous language, nên không phù hợp với mục tiêu giảm
ceremony.

## Topology đích

```text
kakeibo
├── api
│   ├── controller
│   ├── contract
│   ├── mapper
│   └── error
├── contexts
│   ├── identity
│   │   ├── auth
│   │   ├── profile
│   │   └── passwordreset
│   ├── ledger
│   │   ├── account
│   │   ├── category
│   │   ├── transaction
│   │   └── budget
│   ├── imports
│   │   ├── statement
│   │   └── mail
│   ├── receipt
│   └── reporting
├── platform
│   ├── config
│   ├── messaging
│   ├── observability
│   └── security
└── sharedkernel
```

Một feature có thể có:

```text
transaction
├── application
├── domain
└── infrastructure
```

Đây không phải template bắt buộc. Không tạo package rỗng, package giữ chỗ hoặc layer không có
responsibility thật.

## Dependency direction

```text
api -> application
application -> domain
infrastructure -> application/domain
domain -> sharedkernel
```

- Application được phép dùng Spring transaction/service annotation nhưng không import API DTO,
  JPA entity, Spring Data repository hoặc infrastructure implementation.
- Infrastructure triển khai persistence và external technology capability mà application/domain
  cần.
- Giao tiếp xuyên context đi qua application-facing contract có tên theo ubiquitous language của
  context cung cấp capability.
- Không tạo port/adapter chỉ để hai class trong cùng feature gọi nhau.
- `sharedkernel` chỉ chứa domain primitive ổn định; không dùng nó để né dependency cycle.
- Ledger không phụ thuộc Receipt, Imports hoặc Reporting.
- Context không truy cập persistence model của context khác.

## CQRS chọn lọc

DDD bảo vệ business invariant ở write side. CQRS giải phóng read side khỏi việc phải hydrate hoặc
đi qua write-side domain model khi không cần thiết.

- Mutation được điều phối bởi `*CommandService`.
- Read use case có model/query riêng dùng `*QueryService` và `*QueryRepository`.
- Một command service có thể xử lý nhiều command cohesive; không áp dụng `1 Command = 1 Handler`.
- CRUD đơn giản không bị ép thành command/query handler riêng.
- Chỉ tách read/write model khi shape, rule hoặc tốc độ thay đổi thực sự khác nhau.
- Read side có thể dùng JPQL, native SQL hoặc projection tối ưu và vẫn dùng chung PostgreSQL.
- Query model không được dùng ngược lại để thực hiện mutation.
- Reporting là read-side context và không cần domain aggregate giả.

Ví dụ write side:

```text
TransactionController
  -> TransactionCommandService
  -> Transaction / Money / business-rule owner phù hợp
  -> TransactionRepository
  -> conditional synchronous effects
  -> commit
```

Ví dụ read side:

```text
TransactionController
  -> TransactionQueryService
  -> TransactionQueryRepository
  -> TransactionView
```

## Naming convention

Tên class mô tả business capability hoặc technical responsibility, không mô tả lịch sử migration
hay pattern được áp dụng.

- `CanonicalTransactionApplicationService` trở thành `TransactionCommandService`.
- Mutation-only account service dùng `AccountCommandService`; read side dùng
  `AccountQueryService` khi cần.
- `*ApplicationService` được đổi thành `*CommandService`, `*QueryService` hoặc `*Service` theo
  responsibility thực tế.
- Read persistence contract dùng `*QueryRepository`.
- Aggregate persistence contract dùng `*Repository`.
- Historical prefix/suffix như `Canonical` và `Persistence*Adapter` bị loại khi không còn semantic
  value.
- `Controller`, `Repository`, `QueryService`, `Policy`, `Factory`, `Codec`, `Parser`, `Resolver`,
  `Calculator`, `Job`, `Consumer` và `Publisher` được giữ khi mô tả đúng responsibility.
- `Adapter` được giữ cho external technology boundary như Gmail, OCR, object storage, password
  hashing hoặc messaging. Boundary này hợp lệ ngay cả khi hiện chỉ có một implementation, nếu nó
  cô lập third-party technology.

## Reusable component và utility

Không cấm tái sử dụng logic. Cấm catch-all class có owner mơ hồ như `Utils`, `Helper` hoặc
`Common`.

- Logic chỉ dùng trong một class giữ làm private method cho tới khi có reason-to-change độc lập.
- Business invariant ưu tiên thuộc aggregate hoặc value object.
- Rule không thuộc tự nhiên về một aggregate/value object mới dùng domain policy có tên cụ thể.
- Technical reusable logic dùng tên capability như `CandidateCursorCodec`, `PdfPageExtractor` hoặc
  `EmailRoutingResolver`.
- Logic lặp từ ba workflow trở lên kích hoạt design review; không mặc định extract utility.

`MobilePdfUtils` phải được phân rã theo các capability PDF thực sự, không chỉ đổi sang một tên
generic khác.

## Transaction write boundary

`TransactionCommandService` là application write boundary chính nhưng không phải nơi sở hữu mọi
transaction knowledge. Việc phân rã dựa trên responsibility, domain ownership, reason-to-change và
independently testable behavior.

Các khái niệm như `Transaction`, `Money`, `BalanceImpact`, một policy hẹp, một idempotency
component hoặc một event publisher chỉ được tạo/giữ khi code hiện tại chứng minh responsibility
đó thực sự độc lập. Danh sách này không phải template bắt buộc và không được dùng để thay một God
Service bằng class ceremony.

Thứ tự ưu tiên khi gán owner cho business rule:

1. Aggregate/domain entity như `Transaction`.
2. Value object như `Money` hoặc `BalanceImpact`.
3. Domain policy chỉ cho rule thật sự không thuộc tự nhiên về aggregate/value object.
4. Application orchestration cho workflow và IO coordination.
5. Infrastructure cho persistence và third-party technology.

`TransactionRepository` chỉ load/save `Transaction` aggregate. Nó không sở hữu idempotency, event
publishing, balance update hoặc source workflow không liên quan.

### Cross-context command contract

Ledger công khai một application contract dự kiến mang tên `TransactionCommands`. Method/command
phải dùng ubiquitous language của Ledger và thể hiện business intent; không cung cấp API generic
`create(storageShapedRecord)`.

Receipt, Mail Import và Statement Import sở hữu workflow của chính chúng. Ví dụ Receipt confirm
draft trong Receipt context trước, rồi gọi một Ledger intent như `recordImportedTransaction(...)`
chỉ khi “imported transaction” thực sự là concept của Ledger. Ledger contract không có method mang
tên workflow nội bộ như `confirmReceiptTransaction(...)` chỉ vì Receipt là caller.

Command contract chỉ chứa business data Ledger cần và không lộ JPA entity, storage record hoặc
caller-context internal model.

## Code-smell hotspots

Các hotspot được review theo responsibility/domain ownership, không theo số dòng hoặc số method:

- `CanonicalTransactionApplicationService`: loại historical terminology, mixed abstraction,
  storage-shaped contract và business rules không đúng owner.
- `ProcessMailImportRunUseCase`: xem xét tách inbox fetching, provider processing và outcome
  recording khi mỗi stage có lifecycle/test boundary độc lập.
- `RefreshTokenRotationService`: đưa token-family transition và replay rule về domain owner phù
  hợp, giữ transaction orchestration ở application.
- `ReceiptOcrApplicationService`: loại façade forwarding nếu nó chỉ gom các workflow không
  cohesive; caller dùng các application service có responsibility rõ.
- `ReportingApplicationService`: tách theo report/read-model family khi query dependencies và
  reasons-to-change khác nhau.
- `AuthService` và `AuthApplicationService`: loại forwarding hoặc responsibility trùng lặp.
- `MobilePdfUtils`: phân rã thành capability có tên và owner rõ.

Trên năm constructor dependencies hoặc trên bốn đến năm substantial workflows là review signal,
không phải build failure. Không tạo façade mới chỉ để che class explosion.

## Conditional effects, transaction và event

`*CommandService` sở hữu Spring transaction boundary. Cross-context synchronous call có thể join
cùng transaction khi consistency yêu cầu. Domain model không phụ thuộc Spring/JPA.

Write flow tổng quát:

```text
validate/load dependencies
  -> perform domain operation
  -> persist business state
  -> update balance nếu transaction semantics yêu cầu
  -> record command result/idempotency state nếu workflow yêu cầu
  -> append outbox nếu có business/integration event thực sự cần publish
  -> commit
```

Không bắt buộc mọi transaction write phải cập nhật balance, ghi command result hoặc tạo outbox.
Outbox chỉ được ghi khi có event thật và phải atomic với business state liên quan. Consumer chỉ xử
lý projection hoặc side effect chấp nhận eventual consistency.

Không tạo domain/application event chỉ để code trông “DDD hơn”. Event phải diễn tả business fact
hoặc integration contract có consumer thật.

Idempotency không bị gom vào abstraction chung theo mặc định. Transaction command replay, import
dedupe và receipt confirmation có thể giữ cơ chế riêng nếu lifecycle/semantics khác nhau.

## Error handling

```text
Domain/Application exception
  -> GlobalExceptionHandler
  -> stable HTTP status + error code
  -> localized frontend message
```

- Domain exception diễn tả invariant bị vi phạm.
- Application exception diễn tả workflow conflict, not-found hoặc authorization boundary.
- Infrastructure exception được translate trước API boundary.
- Giữ status và error code hiện tại nếu contract đã tồn tại.
- Chỉ thêm error code khi contract hiện tại không diễn tả được lỗi ổn định.
- Response không lộ JPA, Spring Data, Gmail SDK, OCR engine hoặc storage provider.
- Frontend không branch theo raw English exception message.

## Migration plan cấp cao

### Phase 1: Guardrails và Ledger core

- Cập nhật architecture/naming convention và characterization tests.
- Chuẩn hóa account, category, budget và transaction.
- Tách command/read side theo CQRS naming đã duyệt.
- Loại `Canonical`, persistence-shaped application contract và business rule sai owner.
- Chuẩn hóa `TransactionCommands` theo Ledger ubiquitous language.
- Giữ transaction, balance và API behavior hiện tại.

### Phase 2: Workflow và read-side contexts

Chuyển lần lượt Identity, Statement Import, Mail Import, Receipt và Reporting. Mỗi context được tổ
chức feature-first, loại forwarding abstraction không có boundary, giữ external technology adapter
và phân rã hotspot theo responsibility. Focused tests phải pass trước khi chuyển context tiếp theo.

### Phase 3: Cleanup và enforcement

- Xóa historical package/class còn sót.
- Xóa catch-all utility hoặc đổi thành capability cụ thể.
- Hoàn thiện ArchUnit cho dependency direction mới.
- Cập nhật toàn bộ tài liệu canonical từ Hexagonal target sang pragmatic Layered DDD + CQRS.
- Kiểm tra Spring component, entity và repository scanning.
- Chạy full verification và sửa regression.

## Testing strategy

- Characterization tests bảo vệ HTTP endpoint, response shape, status, error code và authorization.
- Transaction tests bảo vệ manual entry, transfer, update, delete, imported transaction, balance
  reversal và idempotency.
- Domain unit tests bảo vệ invariant được chuyển khỏi application service.
- Query tests bảo vệ projection và read-your-writes.
- Cross-context integration tests bảo vệ registration/default categories, statement/mail/receipt
  tới Ledger, transaction deletion consumer và Reporting đọc Ledger.
- Persistence tests bảo vệ source metadata mapping và schema hiện tại.
- ArchUnit bảo vệ package và dependency direction.

Không test implementation detail như số collaborator chính xác hoặc bắt buộc phải có một class
decomposition cụ thể.

## Architecture enforcement

ArchUnit enforce các rule máy móc được:

- Domain không phụ thuộc Spring, JPA, API hoặc infrastructure.
- Application không phụ thuộc API hoặc infrastructure implementation.
- Không import persistence xuyên context.
- Ledger không phụ thuộc Receipt, Imports hoặc Reporting.
- API không truy cập repository/entity trực tiếp.
- Không còn package historical đã bị loại bỏ.

Các rule cần judgment như constructor dependency count, cohesion, policy ownership và abstraction
value nằm trong review checklist thay vì được biến thành rule cứng.

## Verification

```bash
cd backend
./gradlew spotlessApply
./gradlew spotlessCheck
./gradlew test
./gradlew build
git diff --check
```

Ngoài command verification:

- Không có Flyway migration ngoài dự kiến.
- HTTP endpoint, status và error code không đổi.
- Không còn `Canonical` mang ý nghĩa historical.
- Không còn storage-shaped record ở application boundary.
- Tài liệu canonical không mô tả Hexagonal là target architecture.

## Tiêu chí hoàn thành

- Package và class naming toàn backend tuân thủ convention trong tài liệu này.
- Write side dùng cohesive `*CommandService`; read side dùng `*QueryService` khi CQRS có giá trị.
- Business rule được gán cho aggregate, value object, policy hẹp hoặc application orchestration theo
  đúng ownership.
- Repository chỉ sở hữu persistence responsibility.
- External technology được cô lập sau interface/adapter có ý nghĩa.
- Không thay God Service bằng one-method-per-class hoặc abstraction ceremony.
- `TransactionCommands` dùng Ledger ubiquitous language và không lộ persistence/caller internals.
- Conditional balance, idempotency và outbox behavior phản ánh semantics thật.
- API, authorization, schema và observable business behavior được giữ ổn định.
- Focused tests, full backend tests, build, formatting và ArchUnit đều pass.
