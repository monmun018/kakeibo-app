# Quy Tắc Đặt Tên Package Và Class Backend

## 1. Mục đích và Phạm vi

Tài liệu này định nghĩa tiêu chuẩn canonical cho việc tổ chức package, đặt tên class, phân định trách nhiệm layer và sở hữu nghiệp vụ trong backend Kakeibo.

Tiêu chuẩn này áp dụng cho toàn bộ codebase backend (`backend/src/main/java/kakeibo`). Mọi thay đổi code hoặc tái cấu trúc backend phải tuân thủ các quy tắc trong tài liệu này.

## 2. Mô hình Kiến trúc: Pragmatic Layered DDD + CQRS

Backend Kakeibo áp dụng mô hình **pragmatic Layered DDD + CQRS**:
- **Feature-first & Bounded Context**: Mã nguồn được sắp xếp ưu tiên theo Bounded Context (`identity`, `ledger`, `imports`, `receipt`, `reporting`) và Feature (`account`, `category`, `transaction`, `budget` trong Ledger).
- **Thực dụng (Pragmatic)**: Chỉ tạo các layer thực sự có trách nhiệm. Không scaffolding các package rỗng hay tạo abstraction không bảo vệ một boundary có ý nghĩa.
- **Tách biệt Command / Query (CQRS chọn lọc)**: Write side bảo vệ domain invariant; Read side tối ưu truy vấn dữ liệu mà không ép hydrate qua write-side domain aggregate.

## 3. Cấu trúc Package và Dependency Direction

Cấu trúc package tổng quát:
```text
kakeibo
├── api
│   ├── contract
│   ├── controller
│   ├── error
│   └── mapper
├── contexts
│   └── <context>
│       └── <feature>
│           ├── application
│           ├── domain
│           └── infrastructure
├── platform
└── sharedkernel
```

### Quy tắc chiều phụ thuộc (Dependency Direction):
- `api` -> `application`
- `application` -> `domain`
- `infrastructure` -> `application` / `domain`
- `domain` -> `sharedkernel`

### Ranh giới cụ thể:
1. **Domain**: Không phụ thuộc vào bất kỳ framework nào (Spring, JPA, Web API, Jackson). Chỉ chứa business entities, value objects, domain policies và repository interfaces.
2. **Application**: Điều phối use case và workflow. Sử dụng `@Service` hoặc `@Transactional` của Spring nhưng **không** import HTTP DTOs từ API layer, JPA entities, Spring Data repositories hoặc các lớp triển khai cụ thể ở infrastructure.
3. **Infrastructure**: Triển khai các contract persistence và tích hợp công nghệ/bên thứ ba mà application/domain yêu cầu.
4. **Cross-context**: Giao tiếp xuyên context đi qua application contract công khai do context cung cấp capability sở hữu. Context không được truy cập trực tiếp persistence model (JPA entity, DB table, Repository) của context khác.

## 4. CQRS Chọn Lọc và Naming Convention cho Application / Persistence

Tên class mô tả trực tiếp **business capability** hoặc **technical responsibility**, không mang thuật ngữ lịch sử (như `Canonical*`) hay tên pattern hình thức.

### Naming Convention chính:
- **Write side (Command)**: Sử dụng hậu tố `*CommandService` (ví dụ: `TransactionCommandService`, `AccountCommandService`).
- **Read side (Query)**: Sử dụng hậu tố `*QueryService` (ví dụ: `TransactionQueryService`, `AccountQueryService`).
- **Application Service chung**: Sử dụng hậu tố `*Service` khi việc tách Command/Query không đem lại giá trị hoặc cho capability chung.
- **Persistence contract**: Dùng hậu tố `*Repository` để biểu thị contract lưu trữ. Dùng `*QueryRepository` khi contract chuyên phục vụ mô hình đọc.
- **Spring Data JPA**: Dùng `*JpaRepository` cho interface Spring Data và ưu tiên `Jpa*Repository` cho lớp triển khai contract bằng JPA. Chỉ áp dụng quy tắc tự động khi nhận diện được vai trò hoặc công nghệ của type. Interface nghiệp vụ đặt tên theo capability.
- **Hậu tố trách nhiệm chuẩn**: Được giữ lại khi mô tả đúng vai trò: `Controller`, `Repository`, `QueryService`, `Policy`, `Factory`, `Codec`, `Parser`, `Resolver`, `Calculator`, `Job`, `Consumer`, `Publisher`.
- **Loại bỏ hậu tố/tiền tố lịch sử**: Loại bỏ hoàn toàn các tiền tố `Canonical*`, hậu tố application service (thay bằng `*CommandService` / `*QueryService` / `*Service`), và các tên dạng `Persistence*Adapter` khi không còn giá trị semantic.

### Quy tắc CQRS chọn lọc:
- Một `*CommandService` có thể xử lý nhiều command có tính gắn kết (cohesive); không áp dụng cứng đòn `1 Command = 1 Handler`.
- CRUD đơn giản không bắt buộc phải tách thành command/query handler riêng.
- Chỉ tách read/write model khi shape, business rule hoặc tốc độ thay đổi thực sự khác nhau.
- Query model chỉ dùng cho đọc dữ liệu, không dùng ngược lại để thực hiện thay đổi (mutation).

## 5. Trách nhiệm Lưu trữ của Repository

`*Repository` ở domain hoặc application layer là ranh giới persistence-only:
- **Thao tác lưu trữ**: Đọc và ghi dữ liệu thuộc owner của contract. Có thể cung cấp thao tác nguyên tử như row lock, ghi nhận claim idempotency hoặc lưu outbox row khi workflow cần bảo đảm nhất quán trong transaction.
- **Quyết định nghiệp vụ**: Application hoặc domain quyết định replay, xử lý xung đột, khi nào phát sự kiện và tác động số dư. Repository thực hiện thao tác lưu trữ tương ứng. Việc publish ra broker và điều phối workflow thuộc component phụ trách.

## 6. Thứ tự Ưu tiên Gán Owner cho Business Rule

Khi triển khai một business rule, phải gán owner theo thứ tự ưu tiên từ nội tại ra bên ngoài:

1. **Aggregate / Domain Entity** (ví dụ: `Transaction`): Sở hữu các quy tắc kiểm tra trạng thái nội tại, biến đổi dữ liệu của chính nó.
2. **Value Object** (ví dụ: `Money`, `BalanceImpact`): Sở hữu các tính toán nguyên tử, immutability và validation giá trị.
3. **Domain Policy**: Áp dụng cho các quy tắc nghiệp vụ phức tạp không thuộc tự nhiên về một Aggregate hoặc Value Object đơn lẻ (ví dụ: `TransactionCategoryMatchPolicy`).
4. **Application Orchestration**: Điều phối workflow, giao dịch DB (`@Transactional`), và gọi I/O giữa các component.
5. **Infrastructure**: Xử lý mapping persistence và tích hợp công nghệ ngoài.

## 7. Ngoại lệ Đặt tên Adapter cho Third-Party Technology

Hậu tố `Adapter` chỉ được giữ lại cho các ranh giới công nghệ bên thứ ba (external technology boundaries) như:
- Tích hợp Email (Gmail API)
- OCR engine / LLM service
- Object Storage (S3 / Cloud Storage)
- Password Hashing (BCrypt / Argon2)
- Messaging Broker (RabbitMQ)

Ranh giới này hợp lệ ngay cả khi hiện tại chỉ có một implementation duy nhất, vì mục đích của nó là cô lập thư viện/dịch vụ của bên thứ ba khỏi core application logic.

## 8. Quyền kiểm soát Outbox, Idempotency và Event

- **Outbox không bắt buộc cho mọi write transaction**: Chỉ ghi outbox row khi có sự kiện nghiệp vụ hoặc sự kiện tích hợp (business/integration event) thực sự cần phát ra ngoài context.
- **Tính nguyên tử**: Việc ghi outbox row phải nằm trong cùng database transaction với thao tác lưu dữ liệu nghiệp vụ chính.
- **Sự kiện (Event)**: Phải diễn tả một sự thật nghiệp vụ (business fact) có consumer thực tế; không tạo event chỉ để phục vụ hình thức DDD.
- **Idempotency không bị gom chung**: Mỗi workflow (ví dụ: replay giao dịch ledger, deduplication khi import file, confirmation receipt draft) giữ cơ chế idempotency riêng phù hợp với vòng đời và ngữ nghĩa của workflow đó.

## 9. Đặt tên Reusable Component và Phân rã Utility

Cấm tạo các class gom góp (catch-all) có trách nhiệm mơ hồ như `Utils`, `Helper`, hoặc `Common`.

- **Private Method**: Logic chỉ được dùng trong 1 class thì giữ làm `private method` cho đến khi có lý do thay đổi độc lập.
- **Business Invariant**: Ưu tiên đưa vào Aggregate, Value Object hoặc Domain Policy.
- **Technical Utility**: Phải đặt tên theo **capability cụ thể** mà nó cung cấp (ví dụ: `CandidateCursorCodec`, `PdfPageExtractor`, `EmailRoutingResolver`).
- **Quy tắc 3 workflow**: Khi một đoạn logic lặp lại từ 3 workflow trở lên, đó là tín hiệu kích hoạt design review để xem xét abstraction phù hợp, không tự động extract thành utility class generic.

## 10. Review Signal về Cohesion và Tránh Façade Giả

Tín hiệu cần review thiết kế (Cohesion Review Signals):
- Một class có **hơn 5 constructor dependencies**, HOẶC
- Một class xử lý **hơn 4-5 workflows lớn**.

*Lưu ý*: Đây là tín hiệu để review thiết kế chứ không phải lỗi build tự động.
- Chỉ phân rã class khi xác định được một semantic owner độc lập và có ranh giới test riêng.
- **Cấm tạo Façade giả**: Không tạo class façade mới chỉ để bao bọc và chuyển tiếp (forwarding) cuộc gọi tới nhiều service không liên quan nhằm che đậy việc gia tăng số lượng class.

## 11. Quy tắc Ngôn ngữ Chủ thể cho `TransactionCommands`

Ledger context công khai một application contract cho các context khác gọi đến, mang tên `TransactionCommands`.

Quy tắc thiết kế contract:
1. **Sử dụng Ubiquitous Language của Ledger**: Tên phương thức và tham số phải thể hiện ý định nghiệp vụ theo ngôn ngữ của Ledger (ví dụ: `recordImportedTransaction(...)`, `recordDirectTransaction(...)`).
2. **Không dùng storage-shaped signature generic**: Cấm các phương thức dạng `create(storageShapedRecord)` hoặc nhận DTO mang hình thái lưu trữ DB.
3. **Không dùng tên workflow nội bộ của caller**: Ledger contract không được chứa phương thức đặt theo workflow của caller như `confirmReceiptTransaction(...)`. Receipt context xử lý workflow confirm của nó trước, sau đó gọi Ledger intent phù hợp (`recordImportedTransaction(...)`).
4. **Bảo vệ ranh giới dữ liệu**: Command contract chỉ chứa các dữ liệu nghiệp vụ mà Ledger thực sự cần; không tiết lộ JPA entity, storage record hay internal model của caller context.

## JDK type imports

API contract source phải import JDK types và dùng tên ngắn trong signature hoặc implementation. Không viết inline fully-qualified name như `java.util.List<UUID>` hoặc `java.util.Arrays.stream(...)`; cách viết này làm code khó đọc và thường cho thấy import hygiene chưa được kiểm soát.

Gradle task `checkApiContractSourceHygiene` chạy cùng `check` để giữ rule này. Nếu một type bắt buộc phải viết đầy đủ vì xung đột tên, dùng marker `kakeibo: allow-fqcn <fully-qualified-name>` trên cùng dòng và giải thích ngắn lý do.
